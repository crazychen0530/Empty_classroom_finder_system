"""Simulated ONVIF -> MJPEG -> worker, interruption, config refresh, recovery and shutdown."""
import http.server, json, os, subprocess, threading, time, uuid, urllib.request
from pathlib import Path
from xml.etree import ElementTree as ET
ROOT=Path.cwd(); BASE='http://127.0.0.1:8080'; admin=(ROOT/'runtime/admin-test-token').read_text().strip()
room='L'+uuid.uuid4().hex[:10]; cid=None; process=None; outage=threading.Event(); passed=[]
image=(ROOT/'archive/OpenCV_Project_1/teststu6.jpg').read_bytes()
python=str(ROOT/'runtime/vision-py38/Scripts/python.exe')
def sql(q):
    env=os.environ.copy();env['MYSQL_PWD']=os.environ['DB_PASSWORD']
    return subprocess.check_output([r'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe','-u','root','-N','-B','campus_classroom','-e',q],env=env).decode().strip()
def api(path,body,method=None):
    req=urllib.request.Request(BASE+path,data=json.dumps(body).encode(),headers={'Authorization':'Bearer '+admin,'Content-Type':'application/json'},method=method)
    with urllib.request.urlopen(req,timeout=10) as r:
        data=json.load(r);assert data['code']==200;return data.get('data')
def check(value,name):
    assert value,name
    passed.append(name);print('PASS',name,flush=True)
def until(fn,seconds=15):
    deadline=time.monotonic()+seconds
    while time.monotonic()<deadline:
        if fn():return True
        if process and process.poll() is not None:return False
        time.sleep(.3)
    return False
class Camera(http.server.BaseHTTPRequestHandler):
    def do_POST(self):
        raw=self.rfile.read(int(self.headers['Content-Length'])); root=ET.fromstring(raw)
        operation=list(next(e for e in root.iter() if e.tag.endswith('}Body')))[0].tag.rsplit('}',1)[-1]
        origin='http://127.0.0.1:'+str(self.server.server_port)
        if operation=='GetServices':body='<Service><Namespace>http://www.onvif.org/ver20/media/wsdl</Namespace><XAddr>'+origin+'/media</XAddr></Service>'
        elif operation=='GetProfiles':body='<Profiles token="sub"><Encoding>H264</Encoding><Width>640</Width><Height>480</Height></Profiles>'
        elif operation=='GetStreamUri':body='<Uri>'+origin+'/stream</Uri>'
        else:self.send_error(400);return
        data=('<Envelope><Body>'+body+'</Body></Envelope>').encode()
        self.send_response(200);self.send_header('Content-Length',str(len(data)));self.end_headers();self.wfile.write(data)
    def do_GET(self):
        if outage.is_set():self.send_error(503);return
        self.send_response(200);self.send_header('Content-Type','multipart/x-mixed-replace; boundary=frame');self.end_headers()
        try:
            while not outage.is_set():
                self.wfile.write(b'--frame\r\nContent-Type: image/jpeg\r\nContent-Length: '+str(len(image)).encode()+b'\r\n\r\n'+image+b'\r\n');self.wfile.flush();time.sleep(.2)
        except (BrokenPipeError,ConnectionResetError,ConnectionAbortedError):pass
        self.close_connection=True
    def log_message(self,*args):pass
server=http.server.ThreadingHTTPServer(('127.0.0.1',0),Camera);server.daemon_threads=True
threading.Thread(target=server.serve_forever,daemon=True).start()
try:
    sql("INSERT INTO classroom(room_number,building,floor,capacity,campus) VALUES('"+room+"','CAMERA-LIFECYCLE',1,50,'TEST')")
    cid=int(sql("SELECT id FROM classroom WHERE room_number='"+room+"'"))
    origin='http://127.0.0.1:'+str(server.server_port)
    d=api('/api/admin/cameras',dict(name='ONVIF lifecycle fixture',roomNumber=room,source=origin+'/onvif/device_service',mode='ONVIF'))
    camera=d['cameraId'];env=os.environ.copy();env['CAMPUS_CAMERA_TOKEN']=d['token']
    command=[python,str(ROOT/'vision/worker.py'),'--camera-id',str(camera),'--backend',BASE]
    probe=subprocess.run(command+['--probe'],env=env,stdout=subprocess.PIPE,stderr=subprocess.PIPE,timeout=30)
    check(probe.returncode==0 and b'PROBE OK' in probe.stdout,'ONVIF probe decodes first frame')
    check(sql('SELECT COUNT(*) FROM real_time_usage WHERE classroom_id='+str(cid))=='0','probe never writes occupancy')
    with open(ROOT/'runtime/camera-lifecycle.log','wb') as log:
        process=subprocess.Popen(command+['--duration','32'],env=env,stdout=log,stderr=subprocess.STDOUT,creationflags=subprocess.CREATE_NO_WINDOW)
        check(until(lambda: sql('SELECT last_count IS NOT NULL FROM detector_device WHERE id='+str(camera))=='1'),'ONVIF resolved stream reports to backend')
        outage.set()
        check(until(lambda: sql("SELECT stream_state IN ('DISCONNECTED','ERROR','CONNECTING') FROM detector_connection WHERE device_id="+str(camera))=='1' and sql('SELECT last_seen IS NULL FROM detector_device WHERE id='+str(camera))=='1'),'stream outage clears live occupancy')
        api('/api/admin/cameras/'+str(camera),dict(mode='DIRECT',source=origin+'/stream',transport='udp'),method='PUT')
        outage.clear()
        check(until(lambda: sql('SELECT last_count IS NOT NULL FROM detector_device WHERE id='+str(camera))=='1',20),'worker refreshes config and reconnects without restart')
        check(sql('SELECT config_version FROM detector_connection WHERE device_id='+str(camera))=='2','recovered reports match version 2')
        check(process.wait(timeout=40)==0,'worker exits cleanly after bounded duration')
    check(sql("SELECT stream_state FROM detector_connection WHERE device_id="+str(camera))=='STOPPED','graceful shutdown reports STOPPED')
    check(sql('SELECT last_seen IS NULL FROM detector_device WHERE id='+str(camera))=='1','graceful shutdown invalidates live count')
    log=(ROOT/'runtime/camera-lifecycle.log').read_text(errors='replace')
    check('Camera configuration updated' in log,'configuration refresh observed in worker')
    outage.set()
    failed_probe=subprocess.run(command+['--probe','--duration','2'],env=env,stdout=subprocess.PIPE,stderr=subprocess.PIPE,timeout=15)
    check(failed_probe.returncode!=0 and b'PROBE OK' not in failed_probe.stdout,'unavailable stream probe exits with failure')
    (ROOT/'runtime/camera-lifecycle-test-result.json').write_text(json.dumps({'passed':passed,'source':'simulated ONVIF Media2 service returning local MJPEG; no physical RTSP camera'},indent=2))
finally:
    if process and process.poll() is None:
        process.terminate();process.wait(timeout=10)
    outage.set();server.shutdown();server.server_close()
    if cid:
        sql('DELETE FROM detector_device WHERE classroom_id='+str(cid)+'; DELETE FROM real_time_usage WHERE classroom_id='+str(cid)+'; DELETE FROM classroom WHERE id='+str(cid))
        subprocess.run([r'D:\studyfile\nosql\redis-cli.exe','DEL','classrooms:count:v2:'+room],stdout=subprocess.DEVNULL)
