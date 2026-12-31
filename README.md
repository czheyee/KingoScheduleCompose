# 青果课表 & 慧生活 798（KingoScheduleCompose v2.0）

基于 **Kotlin + Jetpack Compose (Material 3)** 构建的原生 Android 校园课表、教务与直饮水客户端，视觉采用 **OPPO ColorOS 17「白色光场」**风格（ColorOS 系统蓝 `#2D7EFC`，支持浅色暖瓷白与深色纯黑 OLED 自动适配）。

## 核心功能
- **ColorOS 17「白色光场」视觉与动效**：
  - `Haze` 实时穿透背景高斯模糊（24dp）
  - Android 13+ AGSL `RuntimeShader` SDF 135° 双端对角纯白光场折射描边
  - COUI 物理弹簧按压与底栏切换动效
- **4 栏悬浮毛玻璃导航（`课表 | 成绩 | 生活 | 我的`）**：
  - **课表**：周视图 7 列网格 + 日视图时间轴、自定义每日作息时间表（8/10/12 节可调）、手动增删课程。
  - **教务导入**：内置真实 WebView 教务网页登录与 JS 表格智能提取（穿透同源 `iframe`，默认预置河南林业职业学院 `https://www.hnfvc.edu.cn`，可自由修改教务网址），一键导入课表、成绩与考试安排。
  - **成绩**：考试倒计时与学业成绩同页合集（绩点/均分 Bento 卡、有效/原始成绩切换）。
  - **生活（慧生活 798 真实直连 `i.ilife798.com`）**：支持图形验证码 + 短信验证码登录与密码登录、真实余额与消费账单同步、CameraX + ML Kit 扫码绑定饮水机、BLE 附近蓝牙设备扫描、远程启停与实时出水计费轮询。
  - **我的**：RFC 5545 `.ics` 日历导出（一键导入系统日历）、桌面 `今日课表` 小组件、Android 16 / ColorOS 17 原生流体云实况通知（`POST_PROMOTED_NOTIFICATIONS` + 流体云一键关水）、内置实时调试日志面板（Logcat 标签 `KingoApp`）。

## 构建说明
1. 使用 **Android Studio Ladybug / Meerkat 及以上版本** 打开项目目录（需 JDK 17、Android SDK 35）。
2. 依赖已配置阿里云 Maven 镜像（`settings.gradle.kts`），等待 Gradle Sync 完成。
3. 连接手机或模拟器后点击 **Run (`app`)**，或执行单元测试：
   ```bash
   ./gradlew testDebugUnitTest assembleDebug
   ```
