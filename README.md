# 灵动岛左置（IslandRight）

本模块基于酷安作者「榴莲岛」的作品「左超级岛」进行二改。

## 功能

- 默认将超级岛左置：首次启动软件时自动读取 SystemUI 挖孔左边缘写入基准 X（岛屿左边），基准 Y 为岛屿中心；之后不再自动干预，用户可手动调整。
- 基准 X 表示岛屿左边缘；小岛同样左对齐，隐藏/回收动画收束到岛屿左边。
- 状态栏左侧时钟与通知区域会自动右移，避免被左置的岛遮挡。
- 自定义调整（参数与原版「左超级岛」一致）：

  | 状态 | 说明 |
  | --- | --- |
  | 大岛 | 主胶囊 / 通知大卡 |
  | 小岛 | 收起后的单个小胶囊 |
  | 副岛 | 主岛右侧的第二个胶囊 |
  | 展开卡 | 点开后的完整媒体卡片 |
  | 岛内媒体封面 | 大岛内专辑封面位置 |
  | 岛内律动图案 | 大岛内律动图案位置 |
  | 副岛图标 | 副岛胶囊里的图标位置 |
  | 功能性软件岛内图标 | 录音、倒计时、秒表等图标 |
  | 第三方软件岛内图标 | 功能性软件岛里的 App 图标 |
  | 充电岛 | 充电 / 快充状态下的岛屿 |

- 软件岛图标默认固定在岛屿右侧 8dp；媒体封面固定右侧 8dp 并上下居中，律动和媒体信息居中，左侧留空。媒体等仍保留 X / Y 微调；功能性/第三方软件岛图标不再提供 X / Y 滑块。大岛位置由主页基准 X / Y 控制，大岛长度也在主页设置。
- 应用上滑/关闭过渡动画的落点改为当前基准 X/Y 锚点。
- 每种样式均有独立的「岛屿长度」滑杆：媒体封面、律动、副岛、副岛图标、功能岛图标、第三方图标、充电岛、小岛、展开卡互不联动；0 表示保持系统宽度，不回退到其他样式。
- 「功能性软件岛内图标」卡片内新增「时间数字显示」位置调整，可单独移动倒计时、秒表、录音等时间数字，不改变功能图标位置。
- 通话上岛时新增独立的「通话计时显示」X / Y 偏移，可单独调整通话计时，不再与其他功能时间数字共享位置。
- 第三方软件岛新增「内容显示」X / Y 偏移，可单独移动第三方 App 岛内文字内容，不影响左侧图标。
- 短信岛（`com.android.mms`）归类到功能性软件岛，图标固定靠右；「短信数字」和「短信提示文字」各有独立 X / Y 偏移，旧版「短信内容」偏移会自动同时迁入两项。
- 验证码短信按系统原生左右模块拆分：右侧数字使用「短信数字」，左侧提示文字使用「短信文字」；不再强制居中模块；短信参数区域提供「立即触发测试短信岛」和「修改短信参数时自动触发测试岛」开关。
- 测试短信岛也可通过广播节点触发：`com.bailan.islandright.action.TRIGGER_SMS_TEST`。
- 验证码焦点通知不再额外弹出悬浮小窗，只保留岛内验证码显示。
- 软件岛图标在右侧 8dp 基础上再向右移动 1px。
- 所有滑块支持点击整行，在底部弹出小米风格精确输入小窗，可直接填写数值并确认。
- 参数 JSON 与原版「左超级岛」兼容，可互相导入导出。
- 设置通过 LSPosed `RemotePreferences` 同步；可选 root 重启系统界面。
- 设置页已简化：单页、无顶栏选项卡、无预览数值、无说明小字和重复段落。
- LSPosed 中只显示应用名「灵动岛左置」，不显示描述小字；应用图标使用系统默认安卓机器人。
- 在系统「设置 → 通知与状态栏」的「状态栏」分组中新增「灵动岛左置」入口，点击直接打开模块设置。
- 主页新增「隐藏桌面图标」开关：开启后仅隐藏桌面启动入口，仍可从系统设置入口或 LSPosed 模块设置打开；开关下方提示「快捷方式已经并入通知与状态栏设置内」。

> 大岛长度统一在主页设置；副岛和充电岛在自定义页只提供长度滑杆，其余样式同时提供偏移和长度。

## 兼容性

| 项目 | 状态 |
| --- | --- |
| 小米10系列 | 按原版同一插件接口适配；真机验证机型：10S（M2102J2SC） |
| 小米10S（M2102J2SC） | 真机验证：HyperOS 3.0.15.0.WPACNXM / Android 16 |
| 系统界面插件 `17.0.3.58.0` | 已核对 Hook 点，默认左置与状态栏避让在真机生效 |
| HyperOS 4 插件 `18.4.3.7.0` | 接口与 Hook 已按原版保留，未在真机验证 |
| 平板 / 折叠屏 / Flip 小屏 | 自动跳过 |
| 展开态 / 媒体 / 功能岛 | 按原版逻辑实现；不同系统版本建议实机验证 |

### 真机验证记录（1.1.0）

- LSPosed 日志中 `IslandRight` 标签可见：`remote config loaded`、`hook ... -> 1` 等记录。
- 小米10S 上 `17.0.3.58.0` 的 `DynamicIslandBaseContentView`、`DynamicIslandContentView`、`DynamicIslandAnimationDelegate`、`DynamicIslandWindowView`、`DynamicIslandEventCoordinator` 目标方法均成功挂载。
- 秒表焦点通知在状态栏左侧显示，状态栏时间右移。

> 实机测试时若多次强制结束系统界面，LSPosed 可能进入安全模式（所有模块暂时失效）。重启手机即可退出；如怀疑某个模块导致崩溃，可在 LSPosed 管理器中先禁用该模块再重启。

## 目录

```text
app/src/main/kotlin/com/bailan/islandright/
├── MainActivity.kt
├── IslandRightApp.kt                 # 同步设置到 LSPosed RemotePreferences
├── data/
│   ├── IslandRightContract.kt        # 键名、状态和默认值
│   ├── IslandParamsJson.kt           # 兼容参数 JSON 导入导出
│   └── SettingsRepository.kt
├── ui/
│   ├── IslandPreview.kt              # 实时预览
│   ├── IslandRightScreen.kt          # 简化后的 MIUIX 设置页
│   └── Theme.kt
├── util/
│   ├── LauncherIcon.kt                # 隐藏/恢复桌面启动别名
│   ├── RootActions.kt
│   └── SystemInfo.kt
└── xposed/
    ├── Cfg.kt                        # Hook 侧参数快照
    ├── Reflect.kt                    # 私有 API 反射工具
    ├── IslandHooks.kt                # 岛屿 Hook（原版移植）
    ├── StatusBarHooks.kt             # 状态栏左侧内容避让
    ├── SettingsHooks.kt              # 系统设置入口
    ├── IslandLog.kt
    ├── IslandRightConfigStore.kt
    └── IslandRightModule.kt
```

## 本地文件

以下目录不纳入 Git，全部放在项目目录内，避免误删：

- `signing/`：本地签名密钥和 `keystore.properties`
- `release/`：本地构建的 APK 与 SHA256 校验文件
- `tools/`：系统 UI 插件参考 APK 与反编译源码

## 许可证

本项目基于酷安作者「榴莲岛」的作品「左超级岛」进行二改，原作品版权归原作者所有。

二改部分代码采用 [MIT + NO CLAUDE License (MITNC-1.0)](LICENSE)（基于 MIT，排除 Anthropic 及其关联方）。

第三方组件：Miuix（Apache 2.0）、libxposed API（Apache 2.0）。
