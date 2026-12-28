# 量一量架构与数据兼容性

本文对应 v2.0.0（12）验收构建，升级基线为 v1.8.0（11）。

## 入口和导航

`LiangApp` 安装本地崩溃记录器，创建测量库及其仓库，按需创建游戏库与仓库，初始化设置、游戏钱包及主题。首次初始化钱包时使用历史累计金币和现有余额中的较大值，写入一次性标记。只有未迁移且已有游戏库的设备会同步查询历史金币。已有迁移标志时直接沿用实际余额，避免覆盖购买后的余额。主题仍在界面创建前同步从 DataStore 读取，避免启动时切错主题。

`MainActivity` 使用一个 FragmentContainerView。四个根页按 Tab 名称作为稳定标签，初次访问时添加。在同一帧内通过 `commitNow` 分离旧根页并重新附加目标根页，重复选择当前项不执行事务。顶层切换不入栈。首页设置图标切到我的，记录由底部导航进入。探索直接打开实验室、选关及各游戏子页。

```mermaid
flowchart TD
    A[MainActivity] --> H[HomeFragment 测量]
    A --> G[GameHomeFragment 探索]
    A --> R[RecordsFragment 记录]
    A --> S[SettingsFragment 我的]
    H --> M[ModuleCatalog 八个测量工具]
    H --> F[FavoritesFragment 编辑常用工具]
    G --> Lab[SensorLabFragment 实验室]
    Lab --> Detail[SensorDetailFragment 采集与实验]
    G --> D[LessonDialog 离线科普]
    H --> Multi[MonitorFragment 多仪表监测]
    H -.快捷切栏.-> S
    S --> C[CalibrationFragment 分贝校准]
    S --> F
    S -.数据管理.-> R
    R --> E[CsvJob]
    S --> E
    G --> L[GameCenterFragment 模式与选关]
    L --> B[GameFragment 迷宫]
    G --> P[皮肤商店 / 成就墙 / 对局记录]
    L --> P
```

- 子页经 `open` 执行 replace 并入栈。事务在保存状态后停止提交，同一次开页尚未入栈时忽略重复请求。栈非空时隐藏导航，由 FragmentManager 逐级返回。记录详情仍用 BottomSheet，临时隐藏导航并保持列表高度。其他根页的返回回调只在空栈启用，回到测量后交给系统。
- Activity 保存选栏名称，FragmentManager 负责还原页面和子栈。滚动容器使用稳定 ID，记录筛选保存分类名和类型键，列表等数据到达后再还原位置。分离根页时销毁视图，Fragment 保留在 CREATED。绑定和订阅由视图生命周期管理，重新附加后重新绑定。测量和探索根页不注册传感器、不申请权限、不启动音频采集或物理循环。
- 根容器统一计算系统栏、挖孔及输入法的安全区。顶部和左右由容器避让，底部在根页分配给导航内边距，在子页分配给容器。新增页面无需重复添加系统栏高度。

## 测量与探索根页

- `HomeFragment` 组合硬件标签、收藏和分类行。`ModuleIconView` 绘制静态示意，`EnvironmentRingView` 只在报告变更时播放 260ms 的进度动画。`RecordDao.observeLatest` 按类型筛选，按创建时间、主键倒序取一条。评分和评价与环境检测页共用 `EnvironmentGrade`，无有效报告显示空环。
- `FavoritesFragment` 用 ItemTouchHelper 移动已选行，草稿随实例状态保存。只有点击保存才写入 DataStore 的 `favorite_tools`。值为按顺序用逗号连接的 `ModuleType.key`，缺少键时使用默认四项，空串表示用户清空。读取时去重、忽略未知键与实验室，最多保留 8 项。
- `GameHomeFragment` 从 SensorManager 枚举本机传感器，从 GameLevels 和 GameMode 读取配置。探索与游戏中心的累计星数均来自 GameStats，选关与解锁仍使用各关最佳成绩。余额订阅 GameProfile.balance，返回探索时重新读取拥有的皮肤。成就没有时间字段，按达成状态和固定优先级选三枚，不新增统计表。
- `SensorLessons` 组装六张双列卡片，`LessonDialog` 通过子 FragmentManager 展示本地资源中的图文说明。无网络请求。

## 记录与我的根页

- `RecordsFragment` 在视图处于 STARTED 时合并 Room 全量记录、筛选状态与当地日期。切换分类只更新选择，不重新查询数据库。`History.build` 在 Default 调度器筛选并统计。记录按创建时间、主键降序排列。RecyclerView 用 ListAdapter 差量更新概览、空状态及行。
- 声音包含分贝，空间包含倾角、方位和海拔，环境包含照度和环境报告。支持工具、时间、关键词、收藏组合筛选。列表按当地自然日分组。多类型展示近七日计数，单类型展示最近 12 条同口径有效读数。未知类型保留在全部中。
- `RecordAnalysis` 按类型拆分测量序列。分贝读数和 Leq、磁北和手动真北及未标注参考的旧记录各自独立。`Statistics` 按当地日、周一开始的周或月分组。线性读数显示极值和均值，方位向量合成后求角，抵消时不提供主方向。趋势只连有数据的周期，最近最多 60 个。选择两条同序列记录时按时间、主键排序计算差值。方位取最短转角。环境趋势按场景和实际权重分组。跨场景对比时，稳定性与突变单列，缺失值保留空缺。
- 点击记录时 `Reading` 解释已知扩展字段，无法解析的字段可从原始信息入口查看。备注与收藏通过独立的 UPDATE 修改。多选按主键跟踪，筛选变化时退出。删除需确认，可用原主键撤销。记录和数据管理共用 Activity 范围的 `CsvJob`，在 IO 线程按快照逐行写出 CSV。
- `DeviceInfo` 读取品牌、型号、Android 版本、显示模式及传感器数量。硬件支持和工具计数复用 `ModuleCatalog`，权限通过现状查询获得，不触发授权或注册监听。版本来自 BuildConfig。主题、磁偏角、偏移及收藏仍使用原有偏好键。

## 视觉资源与复用

- 主题在 `res/values/styles.xml`，颜色由 `values` 和 `values-night` 的同名资源提供。窗口用 bg，普通卡片用 surface，次级面板用 surface_alt。accent、secondary、success、amber、danger 分别表示主色、辅助强调、成功、警告和错误。自绘仪表从当前 Context 取色，尺寸变化时更新波形和照度渐变。
- `dimens.xml` 集中管理 4、8、12、16、20、24、32dp 间距和 8、12、16dp 圆角。标题使用 Text.Page、Text.Title、Text.Section、Text.Card，正文与标签用 Text.Body、Text.Tag，读数用 Readout、Metric 和 Text.Value。字号使用 sp，按钮和标题栏优先使用最小高度配合内容自适应。
- 普通卡、列表组和局部强调分别复用 bg_card、SettingsGroup 和 bg_explore。可点击卡片用 ToolCard，操作用 Action、Action.Secondary、Action.Danger、Action.More 与 ActionIcon，标签用 bg_filter 和 label_tint。二级页复用 Header、ActionIcon.Back 及 BaseScreenFragment.wireHeader，根页不放返回按钮。
- NavItem 使用等宽布局、24dp 矢量图标与 12sp 文字，按选中状态同步着色。后续改版优先组合现有样式和可绘制资源，保留工具的自绘图标，避免在布局或 Canvas 代码里写死主题色。

## 二级页面、绘制与交互

- 根页通过 detach / attach 和淡入淡出切换。工具通过带反向过渡的 replace 入栈，二级页隐藏导航。光照计跳到历史时先返回根页、再切到记录并选中环境下的光照计。指南针和我的调用同一个磁偏角编辑器。
- 测量页固定 Header，可滚动区域与 panel_status 状态区域互斥。BaseScreenFragment 管理状态切换、保存与导出，PermissionScreen 区分硬件缺失、授权和设置入口，MicrophoneScreen 处理初始化失败及重试。录音和相机只在对应操作时申请。Material 弹窗共享 ToolDialog，工具卡使用按压缩放与 Ripple。
- 自绘控件在视图实例内复用 Paint、Path、坐标和颜色。波形、照度、频谱在尺寸改变时生成着色器。频谱标记在接收新主频时更新，罗盘旋转表盘并反向补偿文字。海拔山峰是装饰，未连接历史数据。环境进度环直接使用会话进度，评分环使用 EnvironmentGrade 色阶。主题切换由 Activity 重建后重新取色。
- SensorLabFragment 用 RecyclerView 复用行。行进入可见区域且页面已恢复时才注册读数，移出屏幕或页面暂停时注销。一次性传感器及权限受限的项目仍显示硬件参数。
- 游戏保留原始物理和计分。DirectionKey 分别处理按住、抬起、取消和无障碍单击。选关页保存模式和 AI 难度。商店预览限制刷新频率，按效果缓存球体着色器。动态变色皮肤在颜色改变时仍会更新着色器。

## 各包与数据流

| 包 | 核心类与职责 |
| --- | --- |
| ui | 首页做能力检测，各测量 Fragment 接收操作并渲染，记录、设置、校准页直接订阅仓库 |
| sensor | DeviceSensors 判断能力，SensorHub 在单个使用者范围内注册、转发、注销 |
| audio | AudioEngine 管理麦克风和 PCM 块，Fft 实现基二原地变换 |
| domain | SoundLevel、DecibelStats、SpectrumAnalyzer、Attitude、ScenePlan 和 Samples 负责转换、统计和评分 |
| widget | ArcGaugeView、WaveformView、SpectrumView、BubbleLevelView、CompassDialView、LuxScaleView 用 Canvas 绘制 |
| data | AppDatabase、RecordDao、RecordRepository 和 PrefsRepository 负责测量与设置 |
| game | 关卡、规则、输入、画布与结算，data 存成绩，profile 管钱包和成就，skin 与 ui 管皮肤和页面 |
| util | Format 格式化，CsvExporter 生成并写入 CSV，CrashReporter 保存最近一次异常供下次启动查看 |

测量页通常由 Fragment 调用 ViewModel 启停方法，ViewModel 通过只读 StateFlow 暴露状态。页面在视图生命周期内使用 `repeatOnLifecycle(STARTED)` 收集。采集的实际启停主要跟随 `onResume/onPause`，两者边界不同。销毁视图时清除绑定，ViewModel 在 `onCleared` 兜底释放资源。用户主动保存后，Room 写入记录并通过 Flow 通知首页和记录页。导出读取原始记录，在 IO 调度器写文件。

## 传感器和补光灯

- 每个 SensorHub 持有一组订阅，默认传感器按类型共享 Stream。注册按最快请求周期协商，连续传感器按订阅方周期限频。变化上报型传感器保留最近一次事件供新订阅者使用。最后一个订阅者退出时注销。传感器事件在主线程分发，回调之外需要的三轴数据由使用者复制。
- LevelViewModel 使用加速度解算双轴倾角，首帧直接使用实测值，后续平滑。CompassViewModel 以重力和磁场构造方位基，按采样间隔和最短角差平滑，再叠加磁偏角。锁定只固定方位。磁场每隔至少 250 ms 取一点，最多保留 80 点。弱场、强场告警分别在低于 20、高于 85 μT 时触发，回到 23、80 μT 时解除相应告警。独立判断精度低和方向不可解算。LightViewModel 按照度分档。AltitudeViewModel 平滑气压，使用标准海平面气压估算海拔，参考点保留在页面 ViewModel。
- SensorLabFragment 直接遍历 SensorManager，逐项尝试实时监听。单次触发、受限或注册失败的传感器保留参数展示。暂停注销，销毁时清空行引用。
- TorchFragment 使用 CameraManager 和视图生命周期内的单个闪烁任务。自定义频率按十分之一 Hz 调整，等分亮灭时间。API 33 及以上且硬件最大档位大于 1 时，按设备默认档位初始化。TorchTimer 基于单调时钟记录截止时间，模式切换沿用原截止时间。SOS 的基本单位为 170 ms，点和划分别占 1 和 3 个单位，符号、字母和循环间隔分别为 1、3、7 个单位。模式变更取消旧任务，暂停时尝试关灯并解除回调。硬件不可用或调用失败时停止模式并提示。系统强制占用时无法保证关灯指令成功。

## 音频路径

AudioEngine 使用 44.1 kHz、单声道、16 位 PCM，默认每块 1470 个样本。启动检查最小缓冲、初始化和录音状态。采集线程复用 ShortArray，按实际读取长度计算 RMS，使用 32768 作满量程并设置对数下限。监听器须在回调内消费 PCM。停止时先阻断回调，再停止录音，最多等待线程 400 ms，线程在 finally 中释放录音器。实例身份检查和会话序号防止迟到的帧与中断通知污染新会话。

- **分贝仪** 在校准值就绪后计算相对 dB，第一帧确定极值，平均值为有效块的 dB 算术平均。20～110 dB 是显示区间，统计保留实际值。波形保存 240 个归一化值，发布独立快照。峰值保持 3 秒后逐步衰减。暂停保留统计，重置或偏移变化清空统计，无有效帧返回空快照。
- **SoundSession** 按实际样本数累计时间，末块裁到定时上限。当块值严格大于阈值时计入超限样本。Leq 估算为 `10 log10(Σ(nᵢ × 10^(Lᵢ/10)) / Σnᵢ)`，L 为各块的校准相对声级，n 为有效样本数。每秒保存一个能量均值，满 120 点时成对合并，测量结束补上最后的不完整区间。长测量保留全程趋势，不保存 PCM。
- **频谱** 在环形缓冲中取最近 1024 点，加 Hann 窗，计算幅度谱并聚合为 32 个线性或对数频段。频点间隔约 43.07 Hz，主峰搜索约 40～8000 Hz。暂停重置分析缓冲和峰值。
- **共享会话** MeasurementSession 在主线程启停。分贝仪、频谱、环境检测和多仪表通过 SharedAudio 订阅同一个 AudioEngine，在录音线程同步消费同一块 PCM。最后一次退订时先退出分发锁再停止录音。多仪表每 100 ms 最多计算一次主频，运动传感器请求 40 ms 周期，读数和趋势每 200 ms 刷新。
- **环境检测** EnvCheckViewModel 按单调时钟计时，默认 30 秒，可设 5–3600 秒。每约 200 ms 读取一次光照最新值与本周期内最后一块有效音频的相对声级，计算均值、总体标准差和相邻最大跳变。ScenePlan 建立场景与权重，睡眠对突变评分，其他场景对标准差评分。噪声、照度、变化以实际有效权重加权。零权重或缺失项不参与。中断的音频不计入本次评分，全部无效时不生成报告。旧版评分定义由 EnvironmentScore 和历史测试保留。
- **多仪表** MonitorViewModel 将仪表映射到音频及去重后的传感器集合。暂停释放会话并冻结有效时间，恢复时清空实时值，保留之前的曲线。Samples 在线计算统计量，曲线超过 120 点后隔点抽取，保留首尾。仪表顺序编码为枚举名列表，常用组合保存在 DataStore 的 monitor_sets 中。监测完成后一次写入一条 MONITOR 记录，多种单位不参与同一均值。

## 持久化

测量库为 **版本 2**，独立游戏库仍为 **版本 1**。KSP 将两库结构导出至 `app/schemas`。未启用破坏性回退。时间戳为 Unix 毫秒，实体字段均非空。

### liangyiliang.db / records

| 字段 | SQLite 类型 | 用途 |
| --- | --- | --- |
| id | INTEGER | 自动生成主键 |
| type | TEXT | 原始记录类型键 |
| value | REAL | 当前读数或综合评分 |
| unit | TEXT | 保存时的单位 |
| extra | TEXT | 扩展 JSON 或空串 |
| note | TEXT | 用户可编辑备注，环境报告初始为地点 |
| createdAt | INTEGER | 创建时间，查询按降序排列 |
| favorite | INTEGER | 版本 2 新增，默认 0，收藏为 1 |

| type | 主值 | extra 常见键 |
| --- | --- | --- |
| DECIBEL | 当前相对 dB 或报告估算 Leq | peak、max、min、avg、offset、valueKind（current 或 leq）、durationSec、threshold、overSec、leq、curveDb |
| TILT | 两轴倾角绝对值较大者 | tiltX、tiltY、leveled |
| AZIMUTH | 方位角 | direction、field、declination、northReference、locked、target、turn |
| LUX | 照度 lx | rating、level |
| ALTITUDE | 估算海拔 m | pressureHpa、seaLevelPressureHpa、relativeMeters |
| ENV | 0～100 参考分 | scene、durationSec、place、hasAudio、hasLight、avgDb、dbSpread、avgLux、luxSpread、dbJump、luxJump、weights、effectiveWeights、noiseScore、lightScore、changeScore、breakdown、basis、advice、curveDb、curveLux、gradeLabel，兼容旧标签 |
| MONITOR | 有效仪表数（项） | durationMs、channels（仪表、末值、提示、曲线）、offset、declination |

RecordType 以原始键精确匹配。无法识别时在内存中归为 UNKNOWN，在列表和详情保留原始类型与数值。附加信息按可选 JSON 读取，解析失败时详情可显示原文。CSV 含 UTF-8 BOM、收藏列和公式文本保护。

`AppDatabase.MIGRATION_1_2` 只追加 `favorite INTEGER NOT NULL DEFAULT 0`。原有主键和字段不重写。游戏库不参与迁移。

`MaintenanceModel` 使用系统文件选择器读写本地 JSON。在私有缓存中暂存文件，限制为 32 MiB、10 万条，单条文本总长度不超过 256 Ki 个 UTF-16 代码单元。`MeasurementBackup` 校验格式标识、版本、数量、字段、主键和数值。合并恢复在事务中按除主键外的字段逐条抵扣已有副本，同主键不同内容会分配新键。清空需要二次确认，事务内重新核对完整快照，数据已变化则中止。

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

Preferences DataStore `liang_settings` 保存 `db_offset`（整数，默认 94，范围 70～115）、`theme`（dark、light、system，默认 dark）、可选浮点数 `declination`（手动校正 −30°～30°）及有序收藏 `favorite_tools`。未设置磁偏角代表磁北，手动设置 0° 仍代表已配置。

SharedPreferences `game_profile` 保存 `coin_balance`、`wallet_seeded_v1`、`owned_skins`、`selected_skin` 和 `claimed_achievements`。消费余额与成绩表累计产出用途不同。Room 和钱包之间没有跨存储事务，异常退出时需关注一致性。

## 传感器实验室

详情页核对设备传感器列表序号、类型和名称，保留同类型的不同硬件。每个事件由 LabSeries 复制原始数组，并检查时间戳严格递增、数值有限和维度。连续型传感器按当前段最近约一秒的间隔估算频率。LabPlot 以样本序号为横轴，分段断开。统计增量更新，连续型界面刷新约 10 Hz。LabSession 在配置变化时保留样本。

实验按类型选用 Z 轴、照度或三轴模长。导出先停止监听，取当前样本快照，在 IO 线程通过 CsvExporter 写入 UTF-8 CSV。timestamp_ns 为设备开机以来的传感器事件时间，segment 为采集段号。未校准传感器的附属分量也原样写入。

## 体感游戏生命周期

GameLevels 定义六关，GameScoring 计算星级、AI 目标时间和奖励。GameViewModel 在倒计时内采样稳定姿态，去除零点和死区后按灵敏度输出平滑倾角。GameFragment 管理方向键接管、倒计时和结算展示，BalanceBallView 在 PLAYING 阶段推进碰撞、黑洞、火焰、传送和奖励逻辑。暂停取消倒计时、停止传感器和物理更新，返回后点击继续。销毁视图时断开监听。皮肤预览跟随聚合可见性启停。物理按不超过约 8.33 ms 的子步推进，单帧追赶最多 250 ms。棋盘尺寸变化和配置重建以归一化坐标、速度、计时、冷却和拾取标记恢复。

GameViewModel 保留双人首回合和结算状态。成绩批量写入 Room，结算开始后离开页面不会取消这次写入。GameProfile 分别在一次偏好编辑中完成成就领取与加币、购买与装备。Room 与偏好仍为两套存储，强制终止进程时不具备跨存储原子性。

## 已知边界与演进计划

- 启动时仍同步等待主题偏好和旧钱包迁入，低端设备上需要继续量测冷启动。迷宫在配置重建时可恢复为暂停状态，进程终止后不保留未完成回合。系统杀进程与瞬时硬件占用须在真机继续验证。
- 升级需要相同应用标识和系统认可的签名连续性，见 [交付维护](docs/交付维护.md)。测试覆盖旧表迁移、六类记录、未知类型、异常扩展及自增主键，真机仍需核对原有游戏成绩、资产和偏好。

- 仅在前台采集。多仪表切到后台时暂停，环境检测离开页面即中止。未保存的会话不跨进程恢复。传感器实验室逐个枚举物理传感器，独立于测量工具的默认传感器订阅。
- CSV 已逐行写出，记录查询仍加载全量列表。大数据量需要继续评估内存与分页。游戏结算、启动耗时和高频绘制分配仍应做性能与故障回归。
- 后续改表应分别递增相应库的版本、注册迁移、保留历史 Schema 快照并补充迁移测试。新增可选 JSON 键时保持旧键可读，缺失值不可伪造成真实读数。

## v2.0.0 的界面与资源管理

- 启动窗口沿用仪表图案。API 24–25 读取普通矢量图标，26 起加载自适应图标，33 起提供单色图层。31 起由系统启动屏绘制，旧系统通过启动窗口背景绘制。主界面创建前恢复常规主题，无延时跳转。
- 使用指南与隐私说明共用 `ReferenceFragment`。Fragment 参数选择内容，展开项索引写入状态包。普通返回栈保留来源页面，隐私页只在用户点击管理按钮时打开系统设置。崩溃对话框随宿主销毁而关闭。
- 传感器列表仅在前台注册可见行，使用 `SENSOR_DELAY_NORMAL` 请求更新，具体间隔由设备决定。相同文字不重新赋值。详情采样、曲线、统计和导出仍使用同一份样本，列表刷新率不决定 CSV 的采样频率。
- 商店仅为可见的动态皮肤安排下一次预览，间隔下限 50 ms。静态皮肤、系统关闭动画或省电模式下不安排连续绘制。滑动后重新判断可见区域，离开窗口时取消任务并移除滚动监听。游戏本身的物理步长和计分规则未变。
