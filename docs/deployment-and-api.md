# 部署、摄像头协议与课表接口

## 本机状态

本机 JDK 17、Maven、Visual Studio 2022、MySQL 和 Redis 可用。前后端由 Spring Boot 同端口提供，不需要单独的前端开发服务器。运行 `scripts/start-system.ps1`；查看 `runtime/backend.log` 和 `/api/system/status`。

全新环境：先创建空的 `campus_classroom` 数据库。配置 `SPRING_DATASOURCE_URL`、`SPRING_DATASOURCE_USERNAME`、`SPRING_DATASOURCE_PASSWORD`、`SPRING_REDIS_HOST`、`SPRING_REDIS_PORT`、`JWT_SECRET`、`CAMERA_SECRET_KEY`（32 随机字节的 Base64）。首次没有管理员时，还必须配置 `BOOTSTRAP_ADMIN_USERNAME`、`BOOTSTRAP_ADMIN_PASSWORD`（至少12位）。应用只自动创建缺失的表，不清空既有数据。

Windows 本机 `env.ps1` 自动产生 `runtime/jwt.key` 与 `runtime/camera.key`。部署服务器请自行生成随机 JWT_SECRET，例如 `openssl rand -base64 48`，摄像头加密密钥用 `openssl rand -base64 32`，不要使用 `.env.example` 的占位文本。后者必须与数据库一起备份。`.env` 和 `runtime` 不进入版本控制。

Docker Compose 的 MySQL/Redis 不映射宿主端口，默认应用仅绑定127.0.0.1。需要检测机远程访问时，通过 HTTPS 反向代理提供应用地址，或在受控内网显式设置 APP_BIND_ADDRESS。检测机必须能够直接访问摄像头视频源；服务器并不代替检测机建立视频通道。

## 协议约定

业务响应为 `{code,message,data}`。既要检查 HTTP 状态，也要检查业务 code。管理员接口需 `Authorization: Bearer <登录token>`；普通账号或未登录访问会返回403。登录接口 `POST /api/user/login` 接受 username/password。

### 摄像头

完整的接入流程、连接参数、ONVIF 兼容边界、心跳与配置版本约定，见 [摄像头接入文档](camera-integration.md)。

| 方法 / 路径 | 用途 |
|---|---|
| GET /api/admin/cameras | 管理员设备列表 |
| POST /api/admin/cameras | 注册，body 为 name、roomNumber、source；返回 cameraId 和一次性展示的 token |
| PUT /api/admin/cameras/{id} | 部分更新连接参数或 enabled，保留省略字段，递增配置版本 |
| POST /api/admin/cameras/template | 海康/大华/Axis 地址模板 |
| POST /api/admin/cameras/{id}/rotate-token | 重置密钥，旧密钥立即失效 |
| GET /api/cameras/{id}/config | 检测端读取绑定教室和视频源，需 X-Camera-Token |
| POST /api/cameras/{id}/observations | 检测端上报，需 X-Camera-Token |
| POST /api/cameras/{id}/heartbeat | 检测端连接状态，需 X-Camera-Token、configVersion |

注册示例：

```json
{"name":"六号楼101主摄像头","roomNumber":"060101","source":"rtsp://camera-host/stream"}
```

上报示例（capturedAt 必须在运行时生成，单位 Unix 秒）：

```json
{"count":0,"capturedAt":1794632400,"configVersion":1}
```

人数须为0–10000整数，零人数正常保存。采集时间最多落后30秒、最多超前10秒，请同步服务器和检测机时钟。教室由服务器保存的设备绑定决定，客户端不能通过请求体修改目标教室。密钥仅存SHA-256摘要，停用或重置密钥可阻止后续上报。

人数首先事务性写入MySQL，提交后更新120秒Redis缓存；Redis异常时仍保留数据库数据并可回退读取。超过120秒没有新数据，页面显示待检测，设备显示离线。当前每间教室一路主设备；多摄像头去重融合尚未实现。

C++ 启动脚本会通过 config 接口取得视频源，将设备令牌和源地址放入当前进程环境变量；原来的不鉴权上报、随机人数和模拟接口已停用。C++不会创建无限帧队列，检测按640像素宽进行灰度化和直方图均衡，取最近5帧计数中位数，每3秒发送一次，并检查业务响应。网络失败将在下个心跳重试，输入断流则退出。Windows OpenCV 3.4内置FFmpeg的设备兼容性需现场确认。

跨平台 `vision/worker.py` 使用 OpenCV 4，提供 ONVIF 查询取流、HTTP Digest / WSSE、视频源超时、重连、单帧覆盖缓冲、心跳和配置热更新；不会将失去连接当成零人数继续上报。可用 `--probe` 无人数写入探测，`--duration 30` 有界运行，`--preview` 显示画面。显式断流、停用或更改配置会使实时人数失效；同时间同人数重复上报不刷新有效期。

### 学期和课表

| 方法 / 路径 | 用途 |
|---|---|
| GET /api/admin/integration/terms | 学期配置 |
| POST /api/admin/integration/terms | 新学期 |
| PUT /api/admin/integration/terms/{id} | 修改配置并重建已有课程日期 |
| POST /api/admin/integration/timetable/preview | multipart：file、termId、encoding、columns、roomAliases |
| POST /api/admin/integration/timetable/commit/{previewId} | 确认当前管理员的预览，有效期30分钟，幂等 |
| GET /api/admin/integration/timetable/batches | 最近100条导入记录 |
| DELETE /api/admin/integration/timetable/batches/{id} | 撤销该批次自己的课程 |
| GET /api/schedule/events?date=2030-09-02&roomNumber=060101 | 按真实日期查询，最多2000条节次事件 |

学期 JSON：

```json
{
  "name":"2026-2027 第一学期",
  "startDate":"2026-09-07",
  "weeks":20,
  "periods":{"1":["08:00","08:45"],"2":["08:55","09:40"]},
  "exceptions":{"2026-10-01":null,"2026-10-10":"2026-10-07"}
}
```

必须使用学校实际校历，不会把示例日期自动写入生产数据。节次可按学校调整。前后半学期、单双周、离散周次被标准化为教学周数组，再展开为实际日期。原历史 timetable 表保留用于追溯，不参与新占用查询。

预览返回 previewId、valid、count、最多100条展示记录、errors、warnings。任何错误阻止整批提交，提交时重新核验学期配置和冲突。课程指纹去重；同一教室、实际时间重叠的不同课程阻止导入。提交和预约均使用教室行锁；课表、预约采用半开时间区间，结束等于另一开始不算冲突。待审批、已批准以及历史CONFIRMED预约均占用时间。

批次撤销不会恢复其重复跳过的其他批次课程，也不会删除原始历史课表。修改学期时若与已有预约或其他课表发生冲突，事务回滚。更换具体节次时刻需要撤销受影响批次并重新导入；不能假定已导入的明确时刻会自动变化。

## 验证

`mvn -s scripts/maven-settings.xml -f backend/pom.xml test`：课表解析与日历规则测试。

`scripts/check-integration.py`：本机集成测试，创建带随机前缀的临时教室，验证真实MySQL/Redis与HTTP接口，并在finally中只清理自身测试记录；需要 `runtime/admin-test-token`，该令牌不进入Git。本脚本使用本机MySQL/Redis CLI，不能作为跨平台部署脚本。

运行本机检查前先执行 `. ./scripts/env.ps1`，或自行设置 `DB_PASSWORD`；部分检查也支持 `TEST_MYSQL_PASSWORD`。脚本不包含默认数据库密码；MySQL/Redis CLI 的本机安装路径需按环境调整。

`scripts/check-vision-stream.py`：本机归档图片组成MJPEG流，C++读取、检测、鉴权上报、核验数据库；不使用真实摄像头。样本属于历史归档，未进入Git时需另行提供。

浏览器视觉验收因权限检查拒绝未执行。Docker环境未实机运行。真实设备协议、网络断流恢复、复杂光照与检测准确率仍需现场测试；不能把静态图循环流当成摄像头实测。
