# 摄像头接入与离线验收

更新：2026-11-14。当前没有真实摄像头；本轮验证使用本地 MJPEG 视频流和模拟 ONVIF 服务。本文区分已经实现的接口和仍需实际设备确认的能力。

## 部署后怎么接

1. 把检测机与摄像头放到互通的网络中，确认摄像头 IP、端口、账号和通道号。NVR 的通道号通常对应录像机中的摄像头通道。优先配置 H.264 子码流，分辨率仍须足以看清目标。
2. 在管理员“设备与课表”页面登记教室和设备。可以使用海康、大华、Axis 模板生成地址，也可以输入设备说明书给出的 RTSP/HTTP MJPEG 地址。USB 摄像头填写本机索引 `0` 到 `63`。
3. 如果设备支持 ONVIF，可选择 ONVIF 并填写设备服务地址，例如 `http://192.168.1.64/onvif/device_service`。设备可能需要单独开启 ONVIF、创建 ONVIF 账号、授予媒体访问权限。端口和路径必须以设备实际设置为准；本项目没有扫描局域网或自动开通摄像头服务。
4. 摄像头用户名和密码单独填写；保存后保管一次性展示的**检测端密钥**。摄像头账号用于拉流，检测端密钥用于向本系统鉴权，两者用途不同。编辑时地址、密码留空保留已有值；勾选清除凭证才移除已有账号密码。API 调用者需省略保留字段，不能发送空字符串代替省略。
5. 在检测机安装 Python 及 `vision/requirements.txt`，设置环境变量并先检查连接：

```powershell
$env:CAMPUS_CAMERA_TOKEN='注册后保存的检测端密钥'
python vision/worker.py --camera-id 1 --backend https://你的系统域名 --probe
```

输出 `PROBE OK` 与画面尺寸表示检测端实际解码了一帧；探测不写人数、不上传画面、不改变运行状态。失败返回非零退出码。默认检查 20 秒，可用 `--duration` 调整。

```powershell
python vision/worker.py --camera-id 1 --backend https://你的系统域名
```

不带 `--probe` 时持续检测；`--preview` 显示检测机本地画面，`--duration 30` 限定运行时间。一台设备只运行一个检测进程。后端只收人数、时间和状态；网页不播放原始视频。检测机在摄像头所在网络拉流，后端无需直接访问摄像头网络。跨网络部署可使用受控 VPN 或网关转发，不是填写摄像头局域网地址就能跨网访问。

## 接入能力

| 方式 | 实现与边界 |
|---|---|
| USB | DIRECT 模式，数字索引。需检测机设备权限；容器中还需映射设备。USB 驱动阻塞不受 FFmpeg 网络读取超时控制。 |
| RTSP | DIRECT 模式，TCP 默认，可选 UDP。海康 `/Streaming/Channels/101` 为第一通道主码流，`102` 为子码流；大华 `/cam/realmonitor?channel=1&subtype=0` 为主码流，`subtype=1` 为子码流。 |
| Axis | 模板 `/axis-media/media.amp?camera=1&videocodec=h264`；摄像头具体支持参数需核对型号。 |
| HTTP(S) | 支持解码器能读取的视频源，已离线测试 MJPEG；普通登录页、浏览器播放器网页、云分享页不是视频源。 |
| ONVIF | Python 检测端实现显式地址的 GetServices / GetCapabilities、Media / Media2 GetProfiles / GetStreamUri；支持 WS-Security PasswordDigest 与 HTTP Digest。优先选择低分辨率 H.264 配置，也可指定 Profile Token。取流后使用 OpenCV/FFmpeg 解码。 |
| RTSPS / HTTPS 视频 | 向 OpenCV/FFmpeg 传递 TLS 校验及 CA 参数；是否支持相应协议、编码、证书格式取决于 FFmpeg 构建，须 `--probe` 实测。没有真实 TLS 摄像头验收。 |
| C++ 原生检测端 | 保留直接 USB/RTSP/HTTP 接入，启动脚本传递配置版本和 TCP/UDP 设置，使用帧读取时刻上报。OpenCV 3.4.16；不支持 ONVIF 查询、热更新或 Python 的状态心跳，断流退出，由进程管理器重启。需要这些能力时使用 Python 检测端。 |

ONVIF 是设备能力查询和取流协商，不代表所有支持 ONVIF 的品牌已兼容；本实现不是 ONVIF Profile T/S 认证客户端。设备返回另一个主机的服务或流地址会被拒绝，防止将凭证转发到其他主机；多网卡、NAT、代理和 NVR 返回不同地址时，请填写核实后的 DIRECT 地址。

未实现 GB/T 28181 的 SIP 注册与 RTP 收流、厂商私有 SDK、云 P2P、RTMP 推流服务器、WebRTC 浏览器播放和多机位人数融合。这些需要对应网关或单独的接入模块。

## 接口

管理员接口使用 `Authorization: Bearer <管理员登录令牌>`；设备接口使用 `X-Camera-Token`。同时检查 HTTP 状态及响应 JSON 的 `code`。

| 方法 / 路径 | 内容 |
|---|---|
| POST `/api/admin/cameras/template` | `{vendor,host,port,channel,stream}`；vendor 为 HIKVISION/DAHUA/AXIS，stream 0 主码流、1 子码流；返回不含账号密码的地址，不主动连接摄像头。 |
| POST `/api/admin/cameras` | name、roomNumber、source 必填；其他连接字段见示例。返回 cameraId、token。 |
| GET `/api/admin/cameras` | 设备、脱敏地址、配置版本、连接状态、错误代码、画面尺寸；不返回密码或 URL 查询参数值。 |
| PUT `/api/admin/cameras/{id}` | 部分更新 name、source、mode、username、password、profileToken、transport、openTimeoutMs、readTimeoutMs、enabled、clearCredentials。省略字段保留原值。配置版本递增、旧人数失效。教室绑定不可通过此接口修改。 |
| POST `/api/admin/cameras/{id}/rotate-token` | 生成新检测端密钥；旧密钥立即失效，检测进程需替换密钥并重启。 |
| GET `/api/cameras/{id}/config` | 返回 cameraId、roomNumber、configVersion、connection、兼容 C++ 的 source、心跳与上报间隔。包含拉流所需凭证，禁止缓存，仅提供给该设备。 |
| POST `/api/cameras/{id}/heartbeat` | configVersion、state、可选 errorCode、width、height。健康上报不刷新人数时间。 |
| POST `/api/cameras/{id}/observations` | configVersion、整数 count、整数 capturedAt（Unix 秒）。采集时间须递增；同时间同人数重复上报幂等，不刷新有效期。 |

ONVIF 注册请求示例：

```json
{
  "name":"教学楼101摄像头", "roomNumber":"060101",
  "mode":"ONVIF", "source":"http://192.168.1.64/onvif/device_service",
  "username":"onvif_reader", "password":"设备密码",
  "profileToken":"", "transport":"tcp",
  "openTimeoutMs":5000, "readTimeoutMs":5000
}
```

mode 默认 DIRECT，transport 默认 tcp；连接和读取超时为 1000–30000 毫秒。capturedAt 最多落后服务器 30 秒、最多超前 10 秒；服务器、检测机和摄像头均需校时。人数限 0–10000。旧检测客户端仅在配置版本为 1 时兼容省略 configVersion；升级或修改配置后必须携带当前版本。

state 支持 CONNECTING、STREAMING、DISCONNECTED、ERROR、STOPPED；管理员列表另外计算 NEVER_SEEN、DISABLED、OFFLINE。固定错误代码为 OPEN_FAILED、READ_FAILED、ONVIF_FAILED、NO_FRAMES，避免把含凭证的异常直接写入后端。

## 运行、故障和凭证

- Python 检测端每 10 秒读取配置并发送状态心跳，状态变化时尽快上报；每 3 秒发送一次新画面检测结果。只保存最新一帧，不积压历史视频。断流按约 1/2/4/8/16/30 秒退避重连，配置变化会唤醒重连等待。
- 超过 5 秒没有新帧会报告断流。没有视频、探测失败或停止检测不会上报虚假的 0 人。断流/停用/更改配置立即使 MySQL 中的实时人数失效，并在事务提交后清除 Redis 缓存；异常退出未发心跳时，人数仍遵循最长 120 秒有效期。
- 后端拒绝过期配置的结果、乱序采集时间、错误密钥以及被停用的设备。Python 收到停用或密钥失效会退出，重新启用后需启动检测端。
- 加密连接配置保存在 `detector_connection`，使用 AES-256-GCM 并绑定设备 ID；设备鉴权 token 只保存 SHA-256 摘要。旧设备配置启动时迁移，保留设备 ID 和 token。
- 后端必需 `CAMERA_SECRET_KEY`：32 随机字节的 Base64。Windows `scripts/env.ps1` 自动创建并读取 `runtime/camera.key`。Linux/Compose 可用 `openssl rand -base64 32` 生成并放入 `.env`。它独立于 JWT 密钥，**必须与数据库一起备份**；已有设备时不要重新生成，否则无法解密。密钥错误时启动检查会失败。
- 跨机器的后端连接使用 HTTPS。ONVIF 的 HTTP 请求不跟随重定向、不使用系统代理；HTTPS 默认校验证书。私有 CA 可在检测机设置 `CAMPUS_CAMERA_CA_FILE` 指向可信 PEM CA 文件；不要通过关闭证书校验解决连接问题。视频 TLS 参数依赖解码器支持，现场核对。
- OPEN_FAILED：检查端口、防火墙、用户名密码、编码和视频流路径；ONVIF_FAILED：检查 ONVIF 是否启用、专用账号、时钟、权限和媒体配置；READ_FAILED/NO_FRAMES：检查网络、码率及设备连接数限制。真实设备诊断还需结合设备侧日志。

当前算法仍为 Haar 正面人脸计数，仅用于验证链路。它不能可靠覆盖背对、遮挡、远景教室的人数；生产部署还需要人体检测模型与实际机位评测。视频接入模块与人数上报协议可用于替换后的模型。

## 离线验证

- Java 单元测试：地址与模板验证、特殊字符凭证、加密往返与错密钥/跨设备密文拒绝。
- `vision/test_camera_connection.py`：8 项，模拟 Media/Media2、WSSE 摘要、HTTP Digest 挑战、显式配置、未知配置、跨主机地址和 XML 实体拒绝。
- `scripts/check-camera-api.py`：21 项，验证脱敏、加密、幂等、乱序、断流 MySQL/Redis 失效、部分更新、版本隔离、禁用、清除凭证及密钥轮换。
- `scripts/check-camera-lifecycle.py`：本地模拟 ONVIF 服务返回 MJPEG 地址，验证探测不写人数、检测上报、断流、配置更新、恢复、停止和失败探测。它不证明真实 RTSP 握手和品牌兼容性。
- 原有 29 项课表/API 集成检查、C++/Python 本地 MJPEG 上报和全新数据库初始化测试继续通过。页面仅完成静态结构与 JavaScript 检查，未进行浏览器视觉验收。

## 官方接入资料

- [海康威视 RTSP 取流说明](https://supportusa.hikvision.com/support/solutions/articles/17000129064-how-do-i-get-my-rtsp-stream-)：通道与主/子码流编号。
- [大华网络摄像机 Web 5.0 操作手册](https://materialfile.dahuasecurity.com/uploads/cpq/DOR/PUM0001818/202412/Dahua_Network_Camera_Web_5.0_Operation_Manual_V1.2.2.pdf)：RTSP realmonitor、channel、subtype。
- [Axis VAPIX Video streaming](https://developer.axis.com/vapix/network-video/video-streaming/)：RTSP 与 HTTP 视频地址、参数和鉴权。
- [ONVIF Profile T](https://www.onvif.org/profiles/profile-t/)：媒体能力边界；实现细节核对 [Media WSDL](https://www.onvif.org/ver10/media/wsdl/media.wsdl) 和 [Media2 WSDL](https://www.onvif.org/ver20/media/wsdl/media.wsdl)。
