# 校园空教室查询系统

校园教室查询与预约系统，包含 Spring Boot 后端、静态前端、课表导入和摄像头检测端。前后端统一提供服务，启动后访问 **http://localhost:8080**。支持 MySQL、Redis 和独立部署的检测机。

- 查询：[首页](http://localhost:8080/)
- 登录：[登录页面](http://localhost:8080/login.html)
- 管理员接入：[摄像头、校历与课表导入](http://localhost:8080/integration.html)
- 按实际日期查询：[实际课表](http://localhost:8080/schedule.html)

## 本机启动

先安装 JDK 17、Maven、MySQL 8 和 Redis，创建空数据库 `campus_classroom`。克隆项目：

```sh
git clone https://github.com/crazychen0530/Empty_classroom_finder_system.git
cd Empty_classroom_finder_system
```

Windows PowerShell 首次部署设置数据库密码与初始管理员；密码请自行选择，不要照抄占位文字：

```powershell
$env:DB_PASSWORD='你的数据库密码'
$env:BOOTSTRAP_ADMIN_USERNAME='admin'
$env:BOOTSTRAP_ADMIN_PASSWORD='自行设置至少12位的管理员密码'
```

数据库账号默认 `root`，可通过 `SPRING_DATASOURCE_USERNAME`、`SPRING_DATASOURCE_URL` 覆盖。已有管理员时无需再设置初始化管理员参数。

```powershell
.\scripts\start-system.ps1 -Build
```

脚本构建后将 JAR 复制到 `runtime/campus-app.jar` 启动，日志位于 `runtime/backend.log`。端口已占用时会报错，不会终止其他程序。停止此项目时先核对 `runtime/backend.pid` 对应的 Java 进程，再结束该进程。重新构建不会覆盖正在运行的 JAR。

本机 `scripts/env.ps1` 选择 JDK 17，生成持久的 JWT 密钥 `runtime/jwt.key` 和摄像头配置加密密钥 `runtime/camera.key`。该目录不加入 Git；摄像头密钥应随数据库一起备份，不可随意重新生成。原有账号保持可用，成功登录后旧明文密码自动升级为 PBKDF2 哈希。新注册密码要求至少 8 位。

原开发机器的数据库密码单独保存在被忽略的 `runtime/mysql-password`，由启动脚本加载；仓库不提供数据库或管理员通用密码。

## 新机器部署

提供 `Dockerfile`、`compose.yaml`、`.env.example`。复制 `.env.example` 为 `.env`，替换数据库密码、JWT 密钥、摄像头加密密钥 CAMERA_SECRET_KEY（`openssl rand -base64 32`）和初始管理员密码后执行：

```sh
docker compose up -d --build
```

全新部署自动创建空表与指定的管理员，不导入本机 720 间教室或演示课表。先在基础管理中建立教室，再配置学期和设备。MySQL/Redis 使用持久卷，不向宿主机公开端口。需要外部检测机访问时，为应用配置可达地址和 HTTPS 反向代理。

本机未安装 Docker，Compose 尚未做实际容器启动验收；本机 Java / MySQL / Redis 链路已实测。详见 [部署与接口](docs/deployment-and-api.md)。

## 摄像头接入

1. 管理员在接入页面登记教室、设备名、视频源：USB 用 `0`、`1` 等；网络摄像头使用 RTSP/HTTP 视频地址，或选择 ONVIF 并填写设备服务地址。提供海康、大华、Axis 模板及独立账号密码输入。
2. 保存首次返回的设备密钥。每台设备单独鉴权；每间教室绑定一路主摄像头，避免把重叠视角人数直接相加。
3. 在能访问视频源的检测机运行程序。视频在检测机解码与检测，后端只接收人数、采集时间和心跳，不保存视频。

Windows C++：

仓库不上传 OpenCV SDK 和编译产物。使用 C++ 前需准备 Visual Studio 2022 C++ 工具、CMake，以及 OpenCV 3.4.16 Windows SDK，放到 `third_party/opencv/`，使 `third_party/opencv/build/x64/vc15/lib/OpenCVConfig.cmake` 存在。仅使用 Python 检测端则无需这套 C++ SDK。随仓库提供的人脸模型文件头保留原许可证。

```powershell
.\scripts\build-vision.ps1
$env:CAMPUS_CAMERA_TOKEN='注册设备时返回的密钥'
.\scripts\start-vision.ps1 -CameraId 1 -Backend 'http://localhost:8080'
```

跨平台 Python 检测进程（推荐 Python 3.10+，OpenCV 4）：

```sh
python -m venv .venv
# 激活虚拟环境后
pip install -r vision/requirements.txt
# 设置环境变量 CAMPUS_CAMERA_TOKEN
python vision/worker.py --camera-id 1 --backend http://服务器:8080
```

Python 进程支持 ONVIF Media/Media2 取流、Digest 鉴权、断流退避重连、超时、单帧缓冲和配置热更新；`--probe` 只检查解码，不写人数；`--preview` 显示本地画面。C++ 使用附带的 OpenCV 3.4.16，仅支持直接视频源，发生断流时退出，可由进程管理器重启；配置修改后需重新运行启动脚本。两者不能同时绑定同一台设备运行。详见 [摄像头接入与接口](docs/camera-integration.md)。

当前算法是 Haar 正面人脸计数，不是经过教室场景评测的精确人数识别。背对镜头、遮挡、远景、低照度会漏检；实际设备上线前应进行机位与算法评测。设备协议独立于算法，可替换为更合适的人体检测实现。

## 课表导入

接入页按照 **学期配置 → 上传预览 → 修正错误 → 确认导入** 操作。

- CSV、XLS、XLSX、HTML **列表**、JSON（数组或 kbList/data 数组）；支持中文表头和自定义映射。
- 前后半学期、分段周次、单双周：`1-8`、`9-16`、`1-8,10-16`、`1-16(单)`、`1-16(双)`。
- 节次按学校真实作息配置；支持停课和调休映射；课程展开为实际日期的占用区间。
- 不认识的教室需配置别名，不能猜测映射；错误行阻止整批提交。重复规则去重，提交幂等，可按批次撤销。
- 支持课程与预约冲突检查。课表未覆盖、摄像头未上报或数据过期都会明确标识，不能视为已确认空闲。
- 矩阵课表、PDF、图片、Word、ICS 尚不直接解析，请导出列表或整理为模板；不声称通用适配所有学校的正方、强智版本。

研究依据与格式说明：[课表适配](docs/timetable-formats.md)。模板：[CSV](frontend/templates/timetable.csv)。

## 目录

`backend` 后端；`frontend` 页面；`vision` C++ / Python 检测；`database` 原始历史 SQL；`scripts` 构建与验证；`third_party` Windows SDK；`archive` 历史源码；`runtime` 本机日志、密钥和临时验证产物。

**不要在已有数据库执行 `database/init.sql`，该历史文件含 DROP TABLE。** 应用启动使用 `base-schema.sql` 与 `integration-schema.sql`，仅创建缺失的表，不覆盖已有数据。

## 已验证与限制

- 后端编译、17 项 Java 单元测试、8 项 ONVIF 模拟测试、前端 JavaScript 语法检查通过。
- 新增摄像头 API 21 项和检测端生命周期 11 项离线检查，覆盖凭证保护、版本隔离、断流、配置更新及恢复。
- 本机 API / MySQL / Redis 联调 29 项通过，测试教室与课表已经清理。
- C++ 从本地 MJPEG 测试流读取归档图片，识别 6 张人脸并连续 3 次通过设备鉴权上报，MySQL 回写一致。
- Python/OpenCV4 也通过同一 MJPEG 流验证；独立空数据库启动及管理员初始化通过。完整记录见 [验证结果](docs/validation-results.md)。
- 没有实际摄像头，尚未验证真实 RTSP 设备、机位效果和长期运行；浏览器访问被权限检查拒绝，未做页面视觉验收。

旧迁移记录、历史演示 SQL、归档图片、第三方 SDK、本机密钥与运行日志仅在开发机器保留，不进入仓库。当前查询不使用随机演示人数。本机集成验证脚本依赖 MySQL/Redis CLI 以及测试管理员令牌；视频样本需自行准备，详见部署与验证文档。
