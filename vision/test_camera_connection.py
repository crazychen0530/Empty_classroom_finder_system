import base64
import hashlib
import http.server
import threading
import re
import unittest
from xml.etree import ElementTree as ET
from camera_connection import OnvifClient, CameraConnectionError, MEDIA, MEDIA2, first_text, local_name, resolve_source


class OnvifTests(unittest.TestCase):
    def setUp(self):
        self.protocol = MEDIA2; self.attack = ''; self.requested = ''; self.fallback = False; self.digests = 0; self.challenge = False
        case = self
        class Handler(http.server.BaseHTTPRequestHandler):
            def do_POST(self):
                raw = self.rfile.read(int(self.headers['Content-Length']))
                if case.challenge:
                    auth = self.headers.get('Authorization', '')
                    if not auth:
                        self.send_response(401); self.send_header('WWW-Authenticate', 'Digest realm="camera", nonce="test-nonce", qop="auth", algorithm=MD5'); self.send_header('Content-Length', '0'); self.end_headers(); return
                    values = dict((k, a or b) for k, a, b in re.findall(r'(\w+)=(?:"([^"]*)"|([^, ]+))', auth))
                    md5 = lambda s: hashlib.md5(s.encode()).hexdigest()
                    ha1 = md5('alice:camera:p@ss+word'); ha2 = md5('POST:'+values.get('uri', ''))
                    expected = md5(':'.join([ha1,'test-nonce',values.get('nc',''),values.get('cnonce',''),'auth',ha2]))
                    if values.get('response') != expected:
                        self.send_error(403); return
                root = ET.fromstring(raw)
                nonce = first_text(root, 'Nonce'); created = first_text(root, 'Created')
                actual = first_text(root, 'Password')
                expected = base64.b64encode(hashlib.sha1(base64.b64decode(nonce)+created.encode()+b'p@ss+word').digest()).decode()
                if actual != expected:
                    self.send_error(401); return
                case.digests += 1
                operation = local_name(list(next(e for e in root.iter() if local_name(e.tag) == 'Body'))[0].tag)
                endpoint = 'http://127.0.0.1:'+str(self.server.server_port)+'/media'
                if case.attack == 'redirect':
                    self.send_response(302); self.send_header('Location', 'http://example.invalid/'); self.end_headers(); return
                if operation == 'GetServices':
                    if case.fallback:
                        self.send_error(500); return
                    if case.attack == 'endpoint': endpoint = 'http://example.invalid/media'
                    body = '<Service><Namespace>'+case.protocol+'</Namespace><XAddr>'+endpoint+'</XAddr></Service>'
                elif operation == 'GetCapabilities':
                    body = '<Capabilities><Media><XAddr>'+endpoint+'</XAddr></Media></Capabilities>'
                elif operation == 'GetProfiles':
                    body = '<Profiles token="main"><Encoding>H265</Encoding><Width>1920</Width><Height>1080</Height></Profiles><Profiles token="sub"><Encoding>H264</Encoding><Width>640</Width><Height>360</Height></Profiles>'
                elif operation == 'GetStreamUri':
                    case.requested = first_text(root, 'ProfileToken')
                    uri = 'rtsp://127.0.0.1:554/live'
                    if case.attack == 'stream': uri = 'rtsp://example.invalid/live'
                    body = '<Uri>'+uri+'</Uri>'
                else:
                    self.send_error(500); return
                xml = ('<Envelope><Body>'+body+'</Body></Envelope>').encode()
                if case.attack == 'entity': xml = b'<!DOCTYPE a [<!ENTITY x SYSTEM "file:///secret">]><Envelope>&x;</Envelope>'
                self.send_response(200); self.send_header('Content-Length', str(len(xml))); self.end_headers(); self.wfile.write(xml)
            def log_message(self, *args): pass
        self.server = http.server.ThreadingHTTPServer(('127.0.0.1', 0), Handler)
        self.thread = threading.Thread(target=self.server.serve_forever, daemon=True); self.thread.start()
        self.config = dict(mode='ONVIF', source='http://127.0.0.1:'+str(self.server.server_port)+'/onvif/device_service', username='alice', password='p@ss+word')

    def tearDown(self):
        self.server.shutdown(); self.server.server_close(); self.thread.join()

    def test_media2_and_wsse_digest(self):
        self.assertEqual(resolve_source(self.config), 'rtsp://alice:p%40ss%2Bword@127.0.0.1:554/live')
        self.assertEqual(self.requested, 'sub'); self.assertEqual(self.digests, 3)

    def test_media1_capabilities_fallback(self):
        self.fallback = True; self.protocol = MEDIA
        self.assertTrue(resolve_source(self.config).startswith('rtsp:')); self.assertEqual(self.requested, 'sub')

    def test_explicit_profile(self):
        self.config['profileToken'] = 'main'; resolve_source(self.config); self.assertEqual(self.requested, 'main')

    def test_http_digest_challenge(self):
        self.challenge = True
        self.assertTrue(resolve_source(self.config).startswith('rtsp://alice:'))
        self.assertEqual(self.digests, 3)

    def test_missing_profile_rejected(self):
        self.config['profileToken'] = 'absent'
        with self.assertRaises(CameraConnectionError): resolve_source(self.config)

    def test_credentials_not_forwarded_to_other_host(self):
        for attack in ('endpoint', 'stream', 'redirect'):
            with self.subTest(attack=attack):
                self.attack = attack
                with self.assertRaises(CameraConnectionError): resolve_source(self.config)

    def test_entities_rejected(self):
        self.attack = 'entity'
        with self.assertRaises(CameraConnectionError): resolve_source(self.config)

    def test_direct_credentials(self):
        self.assertEqual(resolve_source(dict(source='rtsp://host/live', username='a@b', password='p:#')), 'rtsp://a%40b:p%3A%23@host/live')
        self.assertEqual(resolve_source(dict(source='0')), 0)


if __name__ == '__main__': unittest.main()
