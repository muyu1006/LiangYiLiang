# 量一量架构与数据兼容性

本文对应 v1.3.2 开发分支。文末的共享采集与迁移流程为后续方案。

## 入口和导航

`LiangApp` 安装本地崩溃记录器，建立两个 Room 数据库和各自的仓库，初始化设置、游戏钱包及主题。首次初始化钱包时使用历史累计金币和现有余额中的较大值，写入一次性标记。当前启动过程用 `runBlocking` 读取主题及历史金币，数据量增长时需关注启动耗时。

`MainActivity` 管理唯一容器和返回栈。根页使用底部导航，切换时清理子页。二级页面经 `open` 执行 Fragment 替换并加入返回栈，隐藏底部导航。大部分测量页通过 `BaseScreenFragment` 接线返回按钮、标题或导出动作。

```mermaid
flowchart TD
    A[MainActivity] --> H[HomeFragment 量一量]
    A --> G[GameHomeFragment 体感乐园]
    H --> M[ModuleCatalog 九个工具入口]
    H --> R[RecordsFragment 历史与导出]
    H --> S[SettingsFragment 设置与导出]
    S --> C[CalibrationFragment 分贝校准]
    G --> L[GameCenterFragment 模式与选关]
    L --> B[GameFragment 迷宫]
    G --> P[皮肤商店 / 成就墙 / 对局记录]
    L --> P
```

## 各包与数据流

| 包 | 核心类与职责 |
| --- | --- |
| ui | 首页做能力检测，各测量 Fragment 接收操作并渲染，记录、设置、校准页直接订阅仓库 |
| sensor | DeviceSensors 判断能力，SensorHub 在单个使用者范围内注册、转发、注销 |
| audio | AudioEngine 管理麦克风和 PCM 块，Fft 实现基二原地变换 |
| domain | SoundLevel、DecibelStats、SpectrumAnalyzer、Attitude、EnvironmentScore 负责转换、统计和评分 |
| widget | ArcGaugeView、WaveformView、SpectrumView、BubbleLevelView、CompassDialView、LuxScaleView 用 Canvas 绘制 |
| data | AppDatabase、RecordDao、RecordRepository 和 PrefsRepository 负责测量与设置 |
| game | 关卡、规则、输入、画布与结算，data 存成绩，profile 管钱包和成就，skin 与 ui 管皮肤和页面 |
| util | Format 格式化，CsvExporter 生成并写入 CSV，CrashReporter 保存最近一次异常供下次启动查看 |

测量页通常由 Fragment 调用 ViewModel 启停方法，ViewModel 通过只读 StateFlow 暴露状态。页面在视图生命周期内使用 `repeatOnLifecycle(STARTED)` 收集。采集的实际启停主要跟随 `onResume/onPause`，两者边界不同。销毁视图时清除绑定，ViewModel 在 `onCleared` 兜底释放资源。用户主动保存后，Room 写入记录并通过 Flow 通知首页和记录页。导出读取原始记录，在 IO 调度器写文件。

## 传感器和补光灯

- SensorHub 注册前先注销旧监听，对请求类型去重，跳过缺失或无权注册的类型，记录注册成功的传感器。拒绝空值、非有限值和不足三轴的运动或磁场数据。回调数组由系统复用，指南针把两种输入分别复制到可复用三轴缓冲。
- LevelViewModel 使用加速度解算双轴倾角，首帧直接使用实测值，后续平滑。CompassViewModel 以重力和磁场构造方位基，使用圆形滤波，再叠加可选的磁偏角。LightViewModel 按照度分档。AltitudeViewModel 平滑气压，使用标准海平面气压估算海拔，参考点保留在页面 ViewModel。
- SensorLabFragment 直接遍历 SensorManager，逐项尝试实时监听。单次触发、受限或注册失败的传感器保留参数展示。暂停注销，销毁时清空行引用。
- TorchFragment 使用 CameraManager 和视图生命周期内的单个闪烁任务。慢闪为亮 650 ms、灭 420 ms。SOS 的基本单位为 170 ms，点和划分别占 1 和 3 个单位，符号、字母和循环间隔分别为 1、3、7 个单位。模式变更取消旧任务，暂停时尝试关灯并解除回调。硬件不可用或调用失败时停止模式并提示。系统强制占用时无法保证关灯指令成功。

## 音频路径

AudioEngine 使用 44.1 kHz、单声道、16 位 PCM，默认每块 1470 个样本。启动检查最小缓冲、初始化和录音状态。采集线程复用 ShortArray，按实际读取长度计算 RMS，使用 32768 作满量程并设置对数下限。监听器须在回调内消费 PCM。停止时先阻断回调，再停止录音，最多等待线程 400 ms，线程在 finally 中释放录音器。实例身份检查和会话序号防止迟到的帧与中断通知污染新会话。

- **分贝仪** 在校准值就绪后计算相对 dB，第一帧确定极值，平均值为有效块的 dB 算术平均。20～110 dB 是显示区间，统计保留实际值。波形保存 240 个归一化值，发布独立快照。峰值保持 3 秒后逐步衰减。暂停保留统计，重置或偏移变化清空统计，无有效帧返回空快照。
- **频谱** 在环形缓冲中取最近 1024 点，加 Hann 窗，计算幅度谱并聚合为 32 个线性或对数频段。频点间隔约 43.07 Hz，主峰搜索约 40～8000 Hz。暂停重置分析缓冲和峰值。
- **环境检测** 由 EnvCheckViewModel 同时管理音频、光照和 30 秒计时。按来源统计均值和总体标准差，少于两帧不展示标准差。双来源评分中噪声、照度和稳定性分别占 42%、38%、20%，单来源按水平 70% 和稳定性 30% 计算。音频异常中断时丢弃本轮不完整音频统计。无数据不生成报告，离开页面中止进行中的检测。

## 持久化

两个数据库均为 **版本 1**，当前 `exportSchema = false`，没有破坏性迁移。时间戳为 Unix 毫秒。实体字段均非空。以下为现有字段，未改变表结构。

### liangyiliang.db / records

| 字段 | SQLite 类型 | 用途 |
| --- | --- | --- |
| id | INTEGER | 自动生成主键 |
| type | TEXT | 原始记录类型键 |
| value | REAL | 当前读数或综合评分 |
| unit | TEXT | 保存时的单位 |
| extra | TEXT | 扩展 JSON 或空串 |
| note | TEXT | 备注，环境报告存地点 |
| createdAt | INTEGER | 创建时间，查询按降序排列 |

| type | 主值 | extra 常见键 |
| --- | --- | --- |
| DECIBEL | 当前相对 dB | peak、max、min、avg、offset、valueKind |
| TILT | 两轴倾角绝对值较大者 | tiltX、tiltY、leveled |
| AZIMUTH | 方位角 | direction、field、declination、northReference |
| LUX | 照度 lx | rating、level |
| ALTITUDE | 估算海拔 m | pressureHpa、seaLevelPressureHpa、relativeMeters |
| ENV | 0～100 分 | durationSec、place、hasAudio、hasLight、avgDb、dbSpread、avgLux、luxSpread、noiseLabel、lightLabel、gradeLabel |

RecordType 以原始键精确匹配。无法识别时在内存中归为 UNKNOWN，在列表和详情保留原始类型与数值。附加信息按可选 JSON 读取，解析失败时详情可显示原文。导出直接使用实体字段，包含原始类型、JSON 和备注。撤销删除会重新插入记录，界面传入 id 为 0 的副本，因此主键可能变化。

### liang_game.db / game_scores

| 字段 | SQLite 类型 | 用途 |
| --- | --- | --- |
| id | INTEGER | 自动生成主键 |
| levelIndex | INTEGER | 从 0 开始的关卡索引 |
| mode | TEXT | solo、ai 或 hotseat |
| playerSlot | INTEGER | 玩家槽位，双人分别为 1、2 |
| timeMs | INTEGER | 对局计时，毫秒 |
| stars | INTEGER | 本局星数 |
| collisions | INTEGER | 碰撞次数 |
| won | INTEGER | 布尔胜负标记 |
| coins | INTEGER | 本局产出金币 |
| createdAt | INTEGER | 写入时间 |

GameScoreDao 查询最近 100 条成绩，按关卡聚合最佳成绩，并为 GameStats 提供即时或持续统计。GameRepository 使用批量插入保存同一轮成绩。双人一轮写两条，统计局数按记录行计算。

### 设置和游戏资产

Preferences DataStore `liang_settings` 保存 `db_offset`（整数，默认 94，范围 70～115）、`theme`（dark、light、system，默认 dark）和可选浮点数 `declination`（手动校正 −30°～30°）。未设置磁偏角代表磁北，手动设置 0° 仍代表已配置。

SharedPreferences `game_profile` 保存 `coin_balance`、`wallet_seeded_v1`、`owned_skins`、`selected_skin` 和 `claimed_achievements`。消费余额与成绩表累计产出用途不同。Room 和钱包之间没有跨存储事务，异常退出时需关注一致性。

## 体感游戏生命周期

GameLevels 定义六关，GameScoring 计算星级、AI 目标时间和奖励。GameViewModel 输出平滑倾角，GameFragment 合并方向键、控制倒计时和结算，BalanceBallView 在 PLAYING 阶段推进碰撞、黑洞、火焰、传送和奖励逻辑。暂停取消倒计时、停止传感器和物理更新，返回后点击继续。销毁视图时断开监听。皮肤预览跟随聚合可见性启停。AchievementEngine 根据成绩统计与已领取集合发奖。

## 已知边界与演进计划

- 当前各页面独立持有采集器。v1.7.0 再按会话管理订阅，协商传感器采样率，以同一时间基准分发音频块和传感器数据，最后一个消费者退出时关闭硬件。当前没有常驻服务。
- 记录页和导出目前读取完整列表，记录量上升后需评估分页及流式写出。游戏结算、启动耗时和高频绘制分配仍应做性能与故障回归。
- 首次修改表结构前，分别启用 Room Schema 导出，配置 KSP 输出目录，保存两库版本 1 的 JSON 并纳入 Git。为每个库单独递增版本并注册明确的 Migration。用旧版空库、完整样本、未知类型及异常 extra 构建迁移测试，检查主键、行数、字段、索引、聚合和设置。迁移失败保留源库，不使用破坏性回退。新增可选 JSON 键时保持旧键可读，缺失值不可伪造成真实读数。
