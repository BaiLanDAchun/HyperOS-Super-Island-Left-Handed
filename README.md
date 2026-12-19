# 灵动岛左置（IslandRight）

本模块基于酷安作者「榴莲岛」的作品「左超级岛」进行二改，采用 MIUIX 风格设置界面，默认左置。

- 版本：`1.1.0`

## 功能

- 默认将超级岛左置：`大岛` / `小岛` 的基准位置由 X、Y 锚点控制。
- 状态栏左侧时钟与通知区域会自动右移，避免被左置的岛遮挡。
- 自定义调整（参数与原版「左超级岛」一致）：

  | 状态 | 说明 |
  | --- | --- |
  | 大岛 | 大岛 / 通知大卡，主胶囊的左锚点 |
  | 小岛 | 收起后的单个小胶囊 |
  | 展开卡 | 点开后的完整媒体卡片 |
  | 岛内媒体封面 | 大岛内专辑封面位置 |
  | 岛内律动图案 | 大岛内律动图案位置 |
  | 副岛图标 | 副岛胶囊里的图标位置 |
  | 功能性软件岛内图标 | 录音、倒计时、秒表等图标 |
  | 第三方软件岛内图标 | 功能性软件岛里的 App 图标 |

- 每项均有 X / Y 偏移滑杆和实时可视化预览。
- 参数 JSON 与原版「左超级岛」兼容，可互相导入导出。
- 设置通过 LSPosed `RemotePreferences` 同步；可选 root 重启系统界面。
- 设置页已简化：单页、无顶栏选项卡、无预览数值、无说明小字和重复段落。
- LSPosed 中只显示应用名「灵动岛左置」，不显示描述小字；应用图标使用系统默认安卓机器人。
- 在系统「设置 → 通知与状态栏」的「状态栏」分组中新增「灵动岛左置」入口，点击直接打开模块设置。
- 主页新增「隐藏桌面图标」开关：开启后仅隐藏桌面启动入口，仍可从系统设置入口或 LSPosed 模块设置打开；开关下方提示「快捷方式已经并入通知与状态栏设置内」。

> 副岛（主岛右侧的第二个胶囊）固定跟随大岛，与原版一样不单独提供滑杆。

## 安装

1. 确认手机已安装支持 libxposed API 101/102 的 LSPosed，并且系统超级岛功能已开启。
2. 从 GitHub Releases 下载并安装最新 APK。
3. 打开 LSPosed 管理器 → 模块 → 启用 **灵动岛左置**（模块列表只显示应用名，不显示描述小字）。
4. 作用域勾选 **系统界面（com.android.systemui）** 和 **设置（com.android.settings）**；设置作用域用于在「通知与状态栏」中添加入口。
5. 重启手机（首次安装/更新模块必须重启；仅重启系统界面不会重新加载模块）。
6. 打开「灵动岛左置」调整参数。多数参数会实时生效；少数动画形态可能需要重启系统界面。

## 发布

仓库只提交源码，不提交 APK 二进制。发布时在 GitHub 页面创建 Release，并把本地构建的 APK 作为 Release 附件上传；SHA256 校验文件可随附件一起发布。

发布新版本时，请同步修改 `gradle.properties` 中的 `appVersionName` / `appVersionCode` 并更新版本说明。

## 兼容性

| 项目 | 状态 |
| --- | --- |
| 小米10系列 | 按参考版同一插件接口适配；真机验证机型：10S（M2102J2SC） |
| 小米10S（M2102J2SC） | 真机验证：HyperOS 3.0.15.0.WPACNXM / Android 16 |
| 系统界面插件 `17.0.3.58.0` | 已核对 Hook 点，默认左置与状态栏避让在真机生效 |
| HyperOS 4 插件 `18.4.3.7.0` | 接口与 Hook 已按参考版保留，未在真机验证 |
| 平板 / 折叠屏 / Flip 小屏 | 自动跳过 |
| 展开态 / 媒体 / 功能岛 | 按参考版逻辑实现；不同系统版本建议实机验证 |

### 真机验证记录（1.1.0）

- LSPosed 日志中 `IslandRight` 标签可见：`remote config loaded`、`hook ... -> 1` 等记录。
- 小米10S 上 `17.0.3.58.0` 的 `DynamicIslandBaseContentView`、`DynamicIslandContentView`、`DynamicIslandAnimationDelegate`、`DynamicIslandWindowView`、`DynamicIslandEventCoordinator` 目标方法均成功挂载。
- 秒表焦点通知在状态栏左侧显示，状态栏时间右移。

> 实机测试时若多次强制结束系统界面，LSPosed 可能进入安全模式（所有模块暂时失效）。重启手机即可退出；如怀疑某个模块导致崩溃，可在 LSPosed 管理器中先禁用该模块再重启。

## 实现要点

- 参考版「左超级岛」的坐标模型：`targetLeft = bigIslandX - cutoutWidth / 2`，`bigIslandX = X锚点 + 大岛X偏移`。
- 自定义参数以原版默认值为 0 点，滑杆显示相对值；Hook 内部使用绝对偏移（`默认值 + 相对值`）。
- 参数文件格式：

```json
{
  "format": "left-island-params",
  "version": 1,
  "on": true,
  "x": 82,
  "y": 60,
  "states": [
    { "key": "big", "name": "大岛", "on": true, "dx": 0, "dy": 0 }
  ]
}
```

- 配置通过 LSPosed RemotePreferences 下发；Hook 侧对连续写入做 80ms 合并，只刷新一次窗口。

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
    ├── IslandHooks.kt                # 岛屿 Hook（参考版移植）
    ├── StatusBarHooks.kt             # 状态栏左侧内容避让
    ├── SettingsHooks.kt              # 系统设置入口
    ├── IslandLog.kt
    ├── IslandRightConfigStore.kt
    └── IslandRightModule.kt
```

## 许可证

本项目基于酷安作者「榴莲岛」的作品「左超级岛」进行二改，原作品版权归原作者所有。

二改部分代码采用 [MIT License](LICENSE)。

第三方组件：Miuix（Apache 2.0）、libxposed API（Apache 2.0）。
