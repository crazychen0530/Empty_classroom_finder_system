import json,os,subprocess,time,uuid,urllib.request,threading,http.server,re
from pathlib import Path
ROOT=Path.cwd();BASE='http://127.0.0.1:8080';token=(ROOT/'runtime/admin-test-token').read_text().strip();room='V'+uuid.uuid4().hex[:10]
mysql=r'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe'
def sql(q):
 e=os.environ.copy();e['MYSQL_PWD']=os.environ['DB_PASSWORD'];return subprocess.check_output([mysql,'-u','root','-N','-B','campus_classroom','-e',q],env=e).decode().strip()
def post(path,data):
 req=urllib.request.Request(BASE+path,data=json.dumps(data).encode(),headers={'Content-Type':'application/json','Authorization':'Bearer '+token})
 with urllib.request.urlopen(req) as r:return json.load(r)
image=(ROOT/'archive/OpenCV_Project_1/teststu6.jpg').read_bytes()
class Stream(http.server.BaseHTTPRequestHandler):
 def do_GET(self):
  self.send_response(200);self.send_header('Content-Type','multipart/x-mixed-replace; boundary=frame');self.end_headers()
  try:
   while True:
    self.wfile.write(b'--frame\r\nContent-Type: image/jpeg\r\nContent-Length: '+str(len(image)).encode()+b'\r\n\r\n'+image+b'\r\n');self.wfile.flush();time.sleep(.2)
  except (BrokenPipeError,ConnectionResetError,ConnectionAbortedError):pass
 def log_message(self,*args):pass
server=http.server.ThreadingHTTPServer(('127.0.0.1',0),Stream);server.daemon_threads=True
threading.Thread(target=server.serve_forever,daemon=True).start()
try:
 sql(f"INSERT INTO classroom(room_number,building,floor,capacity,campus) VALUES('{room}','VISION-TEST',1,50,'TEST')")
 cid=int(sql(f"SELECT id FROM classroom WHERE room_number='{room}'"))
 source='http://127.0.0.1:'+str(server.server_port)+'/stream'
 device=post('/api/admin/cameras',{'name':'Offline MJPEG validation','roomNumber':room,'source':source})['data']
 env=os.environ.copy();env['CAMPUS_CAMERA_TOKEN']=device['token'];env['CAMPUS_CAMERA_SOURCE']=source
 env['PATH']=str(ROOT/'third_party/opencv/build/x64/vc15/bin')+';'+env['PATH']
 command=[str(ROOT/'vision/build/Release/face_detection.exe'),'--room',room,'--backend',BASE+'/api/cameras/'+str(device['cameraId'])+'/observations','--duration','8','--headless']
 if os.environ.get('VISION_TEST_PYTHON'):
  command=[os.environ['VISION_TEST_PYTHON'],str(ROOT/'vision/worker.py'),'--camera-id',str(device['cameraId']),'--backend',BASE,'--duration','8']
 result=subprocess.run(command,cwd=str(ROOT),env=env,stdout=subprocess.PIPE,stderr=subprocess.PIPE,timeout=40)
 output=result.stdout.decode(errors='replace');print(output)
 assert result.returncode==0,(result.returncode,result.stderr.decode(errors='replace'))
 counts=re.findall(r'(?:count|faces)=(\d+) upload=OK',output);assert len(counts)>=2,output
 stored=sql(f'SELECT current_count FROM real_time_usage WHERE classroom_id={cid}')
 assert stored==counts[-1],(stored,counts)
 (ROOT/('runtime/python-vision-test-result.json' if os.environ.get('VISION_TEST_PYTHON') else 'runtime/vision-test-result.json')).write_text(json.dumps({'source':'local MJPEG using archived test image, not a physical camera','reports':len(counts),'lastCount':int(stored),'exitCode':result.returncode},indent=2))
 print('PASS MJPEG -> detection -> authenticated HTTP -> MySQL')
finally:
 server.shutdown()
 row=sql(f"SELECT id FROM classroom WHERE room_number='{room}'")
 if row:
  cid=int(row);sql(f'DELETE FROM detector_device WHERE classroom_id={cid}; DELETE FROM real_time_usage WHERE classroom_id={cid}; DELETE FROM classroom WHERE id={cid}')
 subprocess.run([r'D:\studyfile\nosql\redis-cli.exe','DEL','classrooms:count:v2:'+room],stdout=subprocess.DEVNULL)
