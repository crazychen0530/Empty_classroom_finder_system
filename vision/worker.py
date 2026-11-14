"""Camera edge worker: bounded capture, ONVIF resolution, reconnect and health reporting."""
import argparse
import collections
import os
import random
import statistics
import threading
import time
from pathlib import Path
# Native decoder errors may include credential-bearing URLs. Emit our own fixed diagnostics.
os.environ.setdefault('OPENCV_LOG_LEVEL', 'SILENT')
os.environ.setdefault('OPENCV_FFMPEG_LOGLEVEL', '-8')
import cv2
import requests
from camera_connection import resolve_source, CameraConnectionError


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--camera-id', type=int, required=True)
    parser.add_argument('--backend', default='http://127.0.0.1:8080')
    parser.add_argument('--model', default=str(Path(__file__).parent/'models/haarcascade_frontalface_default.xml'))
    parser.add_argument('--preview', action='store_true')
    parser.add_argument('--duration', type=int, default=0)
    parser.add_argument('--probe', action='store_true', help='Decode one frame without submitting occupancy or heartbeats')
    args = parser.parse_args()
    token = os.environ.get('CAMPUS_CAMERA_TOKEN')
    if not token:
        raise SystemExit('Set CAMPUS_CAMERA_TOKEN before starting the worker.')
    if args.duration < 0:
        raise SystemExit('Duration must be nonnegative.')
    if args.probe and not args.duration:
        args.duration = 20
    session = requests.Session()
    session.headers['X-Camera-Token'] = token
    base = args.backend.rstrip('/')+f'/api/cameras/{args.camera_id}'

    def request(path, data=None):
        response = session.get(base+path, timeout=(3, 5), allow_redirects=False) if data is None else session.post(base+path, json=data, timeout=(3, 5), allow_redirects=False)
        if response.status_code in (401, 403):
            raise SystemExit('Device disabled or credentials rejected; update token and restart.')
        if response.status_code != 200:
            raise requests.RequestException('Backend HTTP failure')
        result = response.json()
        if result.get('code') != 200:
            raise requests.RequestException('Configuration or report rejected; refreshing configuration.')
        return result['data']

    try:
        device = request('/config')
    except (requests.RequestException, ValueError):
        raise SystemExit('Cannot fetch camera configuration; check backend and device token.') from None
    detector = cv2.CascadeClassifier(args.model)
    if detector.empty() and not args.probe:
        raise SystemExit('Could not load Haar cascade model.')
    cv2.setNumThreads(2)
    stopped = threading.Event()
    condition = threading.Condition()
    state = dict(frame=None, sequence=0, captured=0, status='CONNECTING', error='', width=0, height=0, generation=0)
    settings = {'device': device}

    def status(value, error=''):
        with condition:
            state.update(status=value, error=error)
            if value != 'STREAMING':
                state.update(frame=None, captured=0)
                state['generation'] += 1
            condition.notify_all()

    def capture():
        backoff = 1
        while not stopped.is_set():
            with condition:
                current = settings['device']
            version = current['configVersion']
            config = current['connection']
            cap = None
            status('CONNECTING')
            try:
                source = resolve_source(config)
                os.environ['OPENCV_FFMPEG_CAPTURE_OPTIONS'] = 'rtsp_transport;'+config.get('transport', 'tcp')
                if isinstance(source, str) and source.startswith(('https:', 'rtsps:')):
                    ca_file = os.environ.get('CAMPUS_CAMERA_CA_FILE') or requests.certs.where()
                    if not os.path.isfile(ca_file):
                        raise CameraConnectionError('Configured camera CA file does not exist')
                    os.environ['OPENCV_FFMPEG_CAPTURE_OPTIONS'] += '|tls_verify;1|ca_file;'+ca_file
                cap = cv2.VideoCapture(source) if isinstance(source, int) else cv2.VideoCapture(source, cv2.CAP_FFMPEG, [cv2.CAP_PROP_OPEN_TIMEOUT_MSEC, config['openTimeoutMs'], cv2.CAP_PROP_READ_TIMEOUT_MSEC, config['readTimeoutMs']])
                if not cap.isOpened():
                    status('ERROR', 'OPEN_FAILED')
                else:
                    while not stopped.is_set():
                        with condition:
                            if settings['device']['configVersion'] != version:
                                break
                        ok, frame = cap.read()
                        captured = time.time()
                        if not ok or frame is None:
                            status('DISCONNECTED', 'READ_FAILED')
                            break
                        with condition:
                            if settings['device']['configVersion'] != version:
                                break
                            state.update(frame=frame, captured=captured, sequence=state['sequence']+1,
                                         status='STREAMING', error='', width=frame.shape[1], height=frame.shape[0])
                            condition.notify_all()
                        backoff = 1
            except CameraConnectionError:
                status('ERROR', 'ONVIF_FAILED')
            except (cv2.error, ValueError):
                status('ERROR', 'OPEN_FAILED')
            finally:
                if cap is not None:
                    cap.release()
            with condition:
                changed = settings['device']['configVersion'] != version
                if not changed:
                    state['frame'] = None
            if changed:
                backoff = 1
                continue
            print('Camera unavailable; retrying with bounded backoff.', flush=True)
            with condition:
                condition.wait_for(lambda: stopped.is_set() or settings['device']['configVersion'] != version,
                                   timeout=min(30, backoff)+random.uniform(0, .5))
            backoff = min(30, backoff*2)

    worker = threading.Thread(target=capture, daemon=True)
    worker.start()
    history = collections.deque(maxlen=5)
    sequence = -1; generation = -1
    start = time.monotonic(); last_report = start-3; last_health = start-10; last_config = start
    last_status = None; observed = 0
    try:
        while not args.duration or time.monotonic()-start < args.duration:
            now = time.monotonic()
            if now-last_config >= 10:
                try:
                    updated = request('/config')
                    if updated['configVersion'] != device['configVersion']:
                        with condition:
                            settings['device'] = updated
                            state.update(frame=None, captured=0, status='CONNECTING', error='')
                            state['generation'] += 1
                            condition.notify_all()
                        device = updated; history.clear(); last_status = None
                        print('Camera configuration updated; reconnecting.', flush=True)
                except (requests.RequestException, ValueError):
                    print('Backend unavailable; configuration refresh will retry.', flush=True)
                last_config = now
            with condition:
                fresh = condition.wait_for(lambda: state['sequence'] != sequence and state['frame'] is not None, timeout=.25)
                snapshot = state.copy()
                if time.time()-snapshot['captured'] > 5 and snapshot['status'] == 'STREAMING':
                    snapshot.update(status='DISCONNECTED', error='NO_FRAMES')
                valid = fresh and snapshot['status'] == 'STREAMING'
                frame = snapshot['frame'].copy() if valid else None
                if snapshot['generation'] != generation or not valid:
                    history.clear(); generation = snapshot['generation']
            health = (snapshot['status'], snapshot['error'])
            if not args.probe and (health != last_status or now-last_health >= 10):
                try:
                    request('/heartbeat', dict(configVersion=device['configVersion'], state=health[0], errorCode=health[1], width=snapshot['width'], height=snapshot['height']))
                    last_status = health
                    print('Camera state='+health[0]+(' code='+health[1] if health[1] else ''), flush=True)
                except (requests.RequestException, ValueError):
                    last_config = 0
                last_status = health
                last_health = now
            if not valid:
                continue
            sequence = snapshot['sequence']; captured = snapshot['captured']; observed += 1
            if args.probe:
                print(f"PROBE OK width={snapshot['width']} height={snapshot['height']}; no occupancy submitted", flush=True)
                break
            scale = min(1, 640/frame.shape[1])
            resized = cv2.resize(frame, None, fx=scale, fy=scale)
            gray = cv2.equalizeHist(cv2.cvtColor(resized, cv2.COLOR_BGR2GRAY))
            faces = detector.detectMultiScale(gray, scaleFactor=1.1, minNeighbors=5, minSize=(30, 30))
            history.append(len(faces)); count = int(statistics.median(history))
            if time.monotonic()-last_report >= 3:
                try:
                    request('/observations', dict(count=count, capturedAt=int(captured), configVersion=device['configVersion']))
                    print(f"room={device['roomNumber']} faces={count} upload=OK", flush=True)
                except (requests.RequestException, ValueError):
                    print('Report not accepted; refreshing config and waiting for a fresh frame.', flush=True)
                    last_config = 0
                last_report = time.monotonic()
            if args.preview:
                for x, y, w, h in faces:
                    cv2.rectangle(resized, (x, y), (x+w, y+h), (60, 190, 100), 2)
                cv2.imshow('Campus Vision', resized)
                if cv2.waitKey(1) == 27:
                    break
            time.sleep(.08)
    except KeyboardInterrupt:
        pass
    finally:
        stopped.set()
        with condition:
            condition.notify_all()
        if not args.probe:
            try:
                request('/heartbeat', dict(configVersion=device['configVersion'], state='STOPPED'))
            except (requests.RequestException, ValueError, SystemExit):
                pass
        worker.join(timeout=1)
        cv2.destroyAllWindows(); session.close()
    if not observed:
        raise SystemExit('No frames received. Check camera URL, credentials, ONVIF permissions, codec and network access.')


if __name__ == '__main__':
    main()
