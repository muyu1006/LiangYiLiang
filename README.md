# 量一量

一款用于移动应用开发课程设计的 Android 离线测量工具箱。用手机内置传感器观察周围环境，也能用倾斜动作控制迷宫里的小球。

**v1.4.0 开发中**。阶段 1.1 已完成全局样式和四栏导航，待独立审查和真机验收。开发分支为 `feature/v1.4.0-ui-redesign`，构建仍显示 **1.3.2（6）**。基线为已合入 main 的 `v1.3.2` 标签。

## 可以做什么

底部导航依次为测量、探索、记录、我的。首次启动进入测量。进入工具或游戏后隐藏导航，返回时回到上级。在其他根页按系统返回键回到测量，在测量根页按系统返回键交给 Android 处理。

| 入口 | 已实现的功能 |
| --- | --- |
| 测量 | 分贝仪、频谱、水平仪、指南针、光照计、海拔计、手电筒、环境检测、传感器实验室，保留记录和设置快捷入口 |
| 探索 | 传感器实验室、体感乐园，含六关迷宫、单人闯关、人机和双人轮流、方向键、金币皮肤、成就和对局记录 |
| 记录 | 按类型浏览、查看详情、滑动删除及撤销、对比两条光照记录、导出 CSV |
| 我的 | 分贝校准、手动磁偏角、深浅主题与跟随系统、导出全部测量记录、版本信息 |

阶段 1.2 至 1.4 将继续调整四个主页与二级页。常用工具收藏和排序、记录统计图、设备信息面板等仍在规划中。

环境检测在约 30 秒内统计噪声、照度及波动。分贝、倾角、方位、照度、估算海拔和环境报告可保存。Android 10 及以上导出到公共 Download 目录，较早版本使用应用专属目录并提示路径。CSV 保留原始类型键与附加信息，请妥善保管包含地点或备注的文件。

## 构建和运行

- 使用支持 Android Gradle Plugin 9.3.0 的 Android Studio、Android SDK Platform 37 和相应的构建工具。项目采用 Gradle Wrapper 9.5.0、Kotlin、KSP，Gradle 守护进程需要 JDK 25，Java 源码和目标兼容级别为 17。
- 设备最低 Android 7.0（API 24），targetSdk 34。建议在具备相应传感器的真机上验收。
- 打开含 `settings.gradle.kts` 的工程目录，让 Android Studio 生成本机 `local.properties`。也可自行配置 SDK 路径和 `JAVA_HOME`。首次同步需要网络。
- 在 Windows PowerShell 工程根目录运行以下命令。macOS 和 Linux 使用 `./gradlew`。

```powershell
.\gradlew.bat assembleDebug
.\gradlew.bat testDebugUnitTest
.\gradlew.bat lintDebug
# 仅在独立测试设备或模拟器上执行
.\gradlew.bat connectedDebugAndroidTest
```

在 Android Studio 选择 `app` 和目标设备后运行。Debug 包输出至 `app/build/outputs/apk/debug/app-debug.apk`。如 Windows 的测试进程在中文目录中找不到已经编译的测试类，可将项目放在纯英文路径，或用空闲盘符临时映射工程根目录再运行测试。如果 KSP 报告源文件与工程在不同盘符，可在同一映射盘符下为 Gradle 指定独立项目缓存，例如 `--project-cache-dir "$env:TEMP/lyl-gradle-cache"`。

## 权限和硬件

| 权限 | 使用时机 |
| --- | --- |
| RECORD_AUDIO | 分贝、频谱、环境检测。音频块在内存中处理，不保存原始录音 |
| CAMERA | 进入手电筒页后申请，用于控制补光灯 |
| VIBRATE | 游戏碰撞、拾取和失败反馈 |

首页根据硬件能力显示不可用原因。水平仪依赖加速度计，指南针还需磁力计，光照计和海拔计分别需要光线和气压传感器。环境检测缺一项时使用有效数据评分，全部缺失时不生成报告。拒绝麦克风授权后分贝和频谱显示权限提示。实验室中部分传感器只能查看参数。游戏支持方向键输入。

## 精度与限制

手机麦克风的增益和机型会影响结果。分贝读数由 dBFS 加校准偏移得到，平均值按采样块做算术平均。频谱采用 1024 点 FFT，约 43 Hz 一个频点。指南针受磁场干扰，真北依赖手动磁偏角。海拔按标准海平面气压估算，天气变化会影响结果。环境评分使用经验阈值。以上结果适合学习和相对比较，不能代替专业检测或安全判断。闪光时序受系统调度和硬件响应影响。

## 工程索引

- `app/src/main/java/com/example/liangyiliang/` 包含应用入口、`audio`、`domain`、`sensor`、`data`、`ui`、`widget`、`game` 和 `util`。
- `app/src/main/res/` 存放 XML 布局、Material 主题、颜色、动画、图形和文案。界面使用 ViewBinding，状态主要通过 ViewModel、协程和 Flow 传递。Room 和 DataStore 负责本地存储。
- `app/src/test/` 包含 JVM 测试，`app/src/androidTest/` 包含内存数据库与页面测试。仪器测试会安装应用，请使用独立测试环境。
- `gradle/` 保存 Wrapper、版本目录与守护进程配置。

详见 [架构和数据兼容性](ARCHITECTURE.md)、[版本记录](CHANGELOG.md) 与 [开发路线](ROADMAP.md)。
