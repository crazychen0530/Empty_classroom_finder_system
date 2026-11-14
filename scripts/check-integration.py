"""Local integration checks. Creates uniquely named fixtures and removes only those fixtures."""
import json, os, subprocess, time, uuid, urllib.request, urllib.error
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
BASE=os.environ.get('TEST_BACKEND','http://127.0.0.1:8080')
MYSQL=r'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe'
REDIS=r'D:\studyfile\nosql\redis-cli.exe'
TOKEN=(ROOT/'runtime/admin-test-token').read_text().strip()
TAG='T'+uuid.uuid4().hex[:10]
rooms=[TAG+'A',TAG+'B'];term=None;batch=None;camera=None
passed=[]
def sql(query):
    env=os.environ.copy();env['MYSQL_PWD']=(os.environ.get('TEST_MYSQL_PASSWORD') or os.environ['DB_PASSWORD'])
    return subprocess.check_output([MYSQL,'-u','root','--default-character-set=utf8mb4','-N','-B','campus_classroom','-e',query],env=env).decode('utf-8').strip()
def api(path,data=None,method=None,headers=None,auth=True):
    h={'Content-Type':'application/json'}
    if auth:h['Authorization']='Bearer '+TOKEN
    h.update(headers or {})
    body=json.dumps(data).encode() if data is not None else None
    req=urllib.request.Request(BASE+path,data=body,headers=h,method=method)
    try:
        with urllib.request.urlopen(req,timeout=30) as r:return json.load(r)
    except urllib.error.HTTPError as e:return {'code':e.code,'message':e.read().decode()}
def ok(value,name):
    assert value,name
    passed.append(name);print('PASS',name,flush=True)
def preview(csv):
    boundary='Campus'+uuid.uuid4().hex
    data=(f'--{boundary}\r\nContent-Disposition: form-data; name="termId"\r\n\r\n{term}\r\n--{boundary}\r\nContent-Disposition: form-data; name="file"; filename="test.csv"\r\nContent-Type: text/csv\r\n\r\n{csv}\r\n--{boundary}--\r\n').encode()
    req=urllib.request.Request(BASE+'/api/admin/integration/timetable/preview',data=data,headers={'Authorization':'Bearer '+TOKEN,'Content-Type':'multipart/form-data; boundary='+boundary})
    with urllib.request.urlopen(req,timeout=30) as r:return json.load(r)
try:
    for room in rooms:sql(f"INSERT INTO classroom(room_number,building,floor,capacity,campus) VALUES('{room}','E2E',1,50,'TEST')")
    ids=[int(sql(f"SELECT id FROM classroom WHERE room_number='{room}'")) for room in rooms]
    cfg={'name':TAG,'startDate':'2030-09-02','weeks':20,'periods':{'1':['08:00','08:45'],'2':['08:55','09:40']},'exceptions':{'2030-09-02':None,'2030-09-07':'2030-09-02'}}
    r=api('/api/admin/integration/terms',cfg);ok(r['code']==200,'create term');term=r['data']['id']
    csv='课程名称,教室,教师,星期,周次,节次\n'+f'单周,{rooms[0]},测试,周一,1-16(单),1-2\n双周,{rooms[0]},测试,周一,1-16(双),1-2\n前半,{rooms[1]},测试,周一,1-8,1-2\n后半,{rooms[1]},测试,周一,9-16,1-2\n'
    p=preview(csv);ok(p['code']==200 and p['data']['valid'],'preview odd/even + split semester');batch=p['data']['previewId']
    r=api('/api/admin/integration/timetable/commit/'+batch,{});ok(r['code']==200 and r['data']['insertedRules']==8,'commit normalized periods')
    r=api('/api/admin/integration/timetable/commit/'+batch,{});ok(r['data']['alreadyCommitted'],'idempotent commit')
    ok(api('/api/schedule/events?date=2030-09-02&roomNumber='+rooms[0])['data']==[],'holiday skips original date')
    events=api('/api/schedule/events?date=2030-09-07&roomNumber='+rooms[0])['data'];ok(len(events)==2 and events[0]['courseName']=='单周','make-up applies source week and weekday')
    events=api('/api/schedule/events?date=2030-09-09&roomNumber='+rooms[0])['data'];ok(len(events)==2 and events[0]['courseName']=='双周','even week selects even course')
    events=api('/api/schedule/events?date=2030-10-28&roomNumber='+rooms[1])['data'];ok(events[0]['courseName']=='后半','late semester switches course')
    r=api('/api/reservation',{'classroomId':ids[0],'startTime':'2030-09-07 08:10:00','endTime':'2030-09-07 08:40:00','purpose':'E2E'});ok(r['code']!=200,'course blocks reservation')
    r=api('/api/reservation',{'classroomId':ids[0],'startTime':'2030-09-07 08:45:00','endTime':'2030-09-07 08:55:00','purpose':'E2E'});ok(r['code']==200,'half-open interval allows break')
    r=api('/api/reservation',{'classroomId':ids[0],'startTime':'2030-09-07 08:46:00','endTime':'2030-09-07 08:54:00','purpose':'E2E'});ok(r['code']!=200,'pending reservation prevents overlaps')
    invalid=preview('课程名称,教室,星期,周次,节次\n坏数据,UNKNOWN,周一,1-20,1\n');ok(not invalid['data']['valid'],'unknown classroom gives preview error')
    r=api('/api/admin/cameras',{'name':TAG,'roomNumber':rooms[0],'source':'0'});ok(r['code']==200,'register camera');camera=r['data']['cameraId'];key=r['data']['token'];h={'X-Camera-Token':key}
    ok(api(f'/api/cameras/{camera}/config',headers=h,auth=False)['data']['roomNumber']==rooms[0],'camera config binding')
    ok(api(f'/api/cameras/{camera}/observations',{'count':3,'capturedAt':int(time.time())},headers={'X-Camera-Token':'invalid'},auth=False)['code']==401,'reject invalid camera token')
    for count in [3,0]:
        time.sleep(1.05)
        r=api(f'/api/cameras/{camera}/observations',{'count':count,'capturedAt':int(time.time())},headers=h,auth=False);ok(r['code']==200,f'report count={count}')
        ok(sql(f'SELECT current_count FROM real_time_usage WHERE classroom_id={ids[0]}')==str(count),f'MySQL count={count}')
        cached=subprocess.check_output([REDIS,'--raw','GET','classrooms:count:v2:'+rooms[0]]).decode().strip();ok(cached==str(count),f'Redis count={count}')
        ok(api('/api/peoplecount?roomNumber='+rooms[0])['data']['count']==count,f'public query count={count}')
    ok(api('/api/peoplecount?roomNumber='+rooms[1])['data']['count'] is None,'other room remains unknown')
    ok(api(f'/api/cameras/{camera}/observations',{'count':-1,'capturedAt':int(time.time())},headers=h,auth=False)['code']!=200,'reject negative count')
    ok(api(f'/api/cameras/{camera}/observations',{'count':2,'capturedAt':int(time.time())-60},headers=h,auth=False)['code']!=200,'reject stale frame')
    ok(api('/api/admin/cameras',auth=False)['code']==403,'admin API authorization')
    r=api('/api/admin/integration/timetable/batches/'+batch,method='DELETE');ok(r['code']==200,'rollback batch')
    ok(api('/api/schedule/events?date=2030-09-07&roomNumber='+rooms[0])['data']==[],'rollback removes expanded events')
finally:
    # Exact unique fixture IDs/names only; never touch application data outside the fixture set.
    if term:
        sql(f'DELETE e FROM schedule_event e JOIN schedule_rule r ON r.id=e.rule_id WHERE r.term_id={int(term)}')
        sql(f'DELETE FROM schedule_rule WHERE term_id={int(term)}; DELETE FROM schedule_import WHERE term_id={int(term)}; DELETE FROM academic_term WHERE id={int(term)}')
    for room in rooms:
        row=sql(f"SELECT id FROM classroom WHERE room_number='{room}'")
        if row:
            cid=int(row);sql(f'DELETE FROM detector_device WHERE classroom_id={cid}; DELETE FROM reservation WHERE classroom_id={cid}; DELETE FROM real_time_usage WHERE classroom_id={cid}; DELETE FROM classroom WHERE id={cid}')
        subprocess.run([REDIS,'DEL','classrooms:count:v2:'+room],stdout=subprocess.DEVNULL,check=True)
    (ROOT/'runtime/integration-test-result.json').write_text(json.dumps({'passed':passed,'total':len(passed)},ensure_ascii=False,indent=2),encoding='utf-8')
print('ALL CHECKS PASSED:',len(passed))
