import os, subprocess, secrets, time, json, urllib.request
from pathlib import Path
name='campus_verify_'+secrets.token_hex(5)
env=os.environ.copy();env['MYSQL_PWD']=os.environ['DB_PASSWORD']
mysql=r'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe'
def sql(q):return subprocess.check_output([mysql,'-u','root','-N','-B','-e',q],env=env).decode().strip()
process=None
try:
 sql('CREATE DATABASE '+name+' CHARACTER SET utf8mb4')
 appenv=os.environ.copy();appenv.update(SPRING_DATASOURCE_URL='jdbc:mysql://127.0.0.1:3306/'+name+'?serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true',SPRING_DATASOURCE_USERNAME='root',SPRING_DATASOURCE_PASSWORD=env['MYSQL_PWD'],JWT_SECRET=secrets.token_urlsafe(48),BOOTSTRAP_ADMIN_USERNAME='bootstrap_test',BOOTSTRAP_ADMIN_PASSWORD=secrets.token_urlsafe(24),SERVER_PORT='18081')
 with open('runtime/bootstrap-test.log','wb') as log:
  process=subprocess.Popen([r'C:\Program Files\Java\jdk-17\bin\java.exe','-jar','runtime/campus-app.jar'],env=appenv,stdout=log,stderr=subprocess.STDOUT,creationflags=subprocess.CREATE_NO_WINDOW)
  for i in range(30):
   if process.poll() is not None:raise RuntimeError('Fresh deployment failed; see bootstrap-test.log')
   try:
    with urllib.request.urlopen('http://127.0.0.1:18081/api/system/status',timeout=2) as response:status=json.load(response)
    if status['code']==200:break
   except OSError:time.sleep(1)
  else:raise RuntimeError('Fresh deployment timed out')
  assert status['data']['classroomCount']==0
  assert sql("SELECT COUNT(*) FROM "+name+".user WHERE role='ADMIN' AND password LIKE 'pbkdf2$%'")=='1'
  assert len(sql('SHOW TABLES FROM '+name).splitlines())==12
  print('PASS fresh MySQL deployment: 12 tables, hashed bootstrap admin, no demo data')
finally:
 if process is not None:
  process.terminate()
  try:process.wait(timeout=10)
  except subprocess.TimeoutExpired:process.kill();process.wait()
 sql('DROP DATABASE '+name)
