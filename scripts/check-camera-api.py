"""Offline API lifecycle verification; creates and removes only its own room/device."""
import json, os, subprocess, time, uuid, urllib.request, urllib.error
from pathlib import Path
BASE='http://127.0.0.1:8080'; admin=Path('runtime/admin-test-token').read_text().strip()
room='C'+uuid.uuid4().hex[:10]; cid=None; camera=None; passed=[]
def sql(q):
    env=os.environ.copy();env['MYSQL_PWD']=(os.environ.get('TEST_MYSQL_PASSWORD') or os.environ['DB_PASSWORD'])
    return subprocess.check_output([r'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe','-u','root','-N','-B','campus_classroom','-e',q],env=env).decode().strip()
def api(path,body=None,method=None,token=None):
    headers={'Content-Type':'application/json'}
    headers.update({'X-Camera-Token':token} if token else {'Authorization':'Bearer '+admin})
    req=urllib.request.Request(BASE+path,data=None if body is None else json.dumps(body).encode(),method=method,headers=headers)
    try:
        with urllib.request.urlopen(req,timeout=10) as r:return json.load(r)
    except urllib.error.HTTPError as e:return {'code':e.code}
def check(value,name):
    assert value,name
    passed.append(name);print('PASS',name,flush=True)
try:
    sql("INSERT INTO classroom(room_number,building,floor,capacity,campus) VALUES('"+room+"','CAMERA-TEST',1,50,'TEST')")
    cid=int(sql("SELECT id FROM classroom WHERE room_number='"+room+"'"))
    check(api('/api/admin/cameras/template',{'vendor':'HIKVISION','host':'192.168.1.64','channel':2})['data']['source'].endswith('/202'),'vendor template channel mapping')
    r=api('/api/admin/cameras',dict(name='Offline camera protocol',roomNumber=room,source='rtsp://alice:secret%40pass@127.0.0.1:554/live?token=hidden',transport='tcp'))
    check(r['code']==200,'register credential-bearing source');camera=r['data']['cameraId'];token=r['data']['token'];base='/api/cameras/'+str(camera)
    row=next(d for d in api('/api/admin/cameras')['data'] if d['id']==camera)
    check('secret' not in json.dumps(row) and 'hidden' not in json.dumps(row),'admin API redacts password and query tokens')
    stored=sql('SELECT encrypted_config FROM detector_connection WHERE device_id='+str(camera))
    check('secret' not in stored and 'rtsp' not in stored,'database encrypted connection')
    cfg=api(base+'/config',token=token)['data'];check(cfg['connection']['password']=='secret@pass' and cfg['configVersion']==1,'authenticated device obtains config')
    captured=int(time.time())-2
    payload=dict(count=4,capturedAt=captured,configVersion=1)
    check(api(base+'/observations',payload,token=token)['code']==200,'accept current frame')
    seen=sql('SELECT last_seen FROM detector_device WHERE id='+str(camera));time.sleep(1.05)
    check(api(base+'/observations',payload,token=token)['data']['duplicate'],'idempotent duplicate')
    check(sql('SELECT last_seen FROM detector_device WHERE id='+str(camera))==seen,'duplicate does not refresh freshness')
    check(api(base+'/observations',dict(payload,capturedAt=captured-1),token=token)['code']!=200,'reject out of order')
    check(api(base+'/heartbeat',dict(state='DISCONNECTED',errorCode='READ_FAILED',configVersion=1),token=token)['code']==200,'disconnect heartbeat')
    check(sql('SELECT last_count IS NULL FROM detector_device WHERE id='+str(camera))=='1','disconnect clears live device count')
    check(sql('SELECT update_time<DATE_SUB(NOW(),INTERVAL 120 SECOND) FROM real_time_usage WHERE classroom_id='+str(cid))=='1','disconnect invalidates database count')
    cached=subprocess.check_output([r'D:\studyfile\nosql\redis-cli.exe','EXISTS','classrooms:count:v2:'+room]).decode().strip()
    check(cached=='0','disconnect invalidates Redis count')
    check(api('/api/admin/cameras/'+str(camera),dict(transport='udp'),method='PUT')['code']==200,'partial configuration update')
    cfg=api(base+'/config',token=token)['data'];check(cfg['configVersion']==2 and cfg['connection']['password']=='secret@pass','version increments and credentials preserved')
    check(api(base+'/observations',dict(count=1,capturedAt=int(time.time()),configVersion=1),token=token)['code']!=200,'reject old configuration frame')
    check(api(base+'/observations',dict(count=1,capturedAt=int(time.time()),configVersion=2),token=token)['code']==200,'accept new configuration frame')
    api('/api/admin/cameras/'+str(camera),{'enabled':False},method='PUT')
    check(api(base+'/config',token=token)['code']==403,'disabled device rejected')
    api('/api/admin/cameras/'+str(camera),{'transport':'tcp'},method='PUT')
    check(api(base+'/config',token=token)['code']==403,'partial update does not reenable device')
    api('/api/admin/cameras/'+str(camera),{'enabled':True,'clearCredentials':True},method='PUT')
    cfg=api(base+'/config',token=token)['data'];check(cfg['connection']['password']=='' and cfg['connection']['username']=='','explicit credential removal')
    rotated=api('/api/admin/cameras/'+str(camera)+'/rotate-token',{})['data']['token']
    check(api(base+'/config',token=token)['code']==401 and api(base+'/config',token=rotated)['code']==200,'token rotation revokes old token')
    Path('runtime/camera-api-test-result.json').write_text(json.dumps({'passed':passed,'physicalCamera':False},indent=2))
finally:
    if cid:
        sql('DELETE FROM detector_device WHERE classroom_id='+str(cid)+'; DELETE FROM real_time_usage WHERE classroom_id='+str(cid)+'; DELETE FROM classroom WHERE id='+str(cid))
        subprocess.run([r'D:\studyfile\nosql\redis-cli.exe','DEL','classrooms:count:v2:'+room],stdout=subprocess.DEVNULL)
