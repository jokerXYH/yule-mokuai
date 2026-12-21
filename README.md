# 星图游廊（娱乐模块 2.7.1）

原生 Android 精品休闲与深空策略卡牌合集，配套 1:1 交互式网页版预览。

已移除旧版 `史莱姆防线`、`记忆翻翻牌`、`方块拼图`、`像素贪吃蛇`，打磨为**深海星图靛蓝 + 蚀刻黄铜星盘 + 暖象牙指令牌**复古手作风格的五款游戏。

![星海四舰深空横屏预览](preview.png)

## 核心游戏

| 游戏 | 朝向 | 玩法与手感亮点 |
| --- | --- | --- |
| **植灵庭院 · 奇植合演** | 横屏全屏 | **四大流派原创奇植杂交塔防**（古风悬灯/镇岳石/红莲炮 · 自然弹丸芽 · 魔法倒垂水母兰/赤炎龙首壁 · 科技青铜电弧苇连锁闪电/极光雷霜塔/星轨电磁弩）；PvZ 2/3 经典纯黑大高光萌眼追踪、慢节拍非均匀丧尸蹒跚拖步与断臂掉甲物理拆件；两章 6 关渐进解锁（含晨风坠露/裂地伏兵/雷云天雷事件）、可选头顶防挡脸血条、无尽三选一肉鸽赐福与动效慢放展台 |
| **梦想甜品屋** | 竖屏 | **2.5D 微缩甜品屋经营 × 单手大格 7×7 备料合成**；三套 35° 等距立体主题（奶油法式/日系原木/阳光玻璃花房，支持一键展开全景巡店）、32 件精建美食、4 台进化母体设备、20 位零换皮分段骨骼活人角色、实体保鲜冷柜（6~18 格）与 5 秒撤销脚踏回收桶、18 组开罗相性、6 辅料创意研发、7 日甜品大赛与双槽断电存档（双端 1,000 轮×60 天压测死局率 0.00%） |
| **星海四舰** | 横屏全屏 | 深空 4 人身份策略卡牌（一旗舰 · 两叛军 · 一独行客）、70 张直观命名牌堆（卡面自带 4~6 字功能副标与 23 张复古铜版蚀刻徽纹）、10 艘 256×256 高清立体动态微缩战舰（多喷口尾焰、瞄准转舵、后坐力/击退/侧滑闪避/战损烟火与分阶段解体）；网页端接入 **PixiJS v8 WebGL** 加色辉光特效层，原生安卓端采用 `PorterDuff.Mode.ADD` 硬件加色渲染，双端共用 24 张 **Kenney Particle Pack (CC0 1.0)** 粒子贴图呈现暗烟衬底 + 加色火光/炮口爆燃/电弧/星阵/冲击波；经双端 10,000 局确定性蒙特卡洛仿真精调（差异 0 局、单舰胜率极差 4.55%、0 和局、局均 10.12 轮） |
| **琉璃消消** | 竖屏 | **点消 + 滑换三消**双手感 × **闯关 / 真·不限步无尽 / 1分钟竞速 / 每日1分钟同步盘挑战**四玩法；内置宣纸手作排行榜（今日榜 + 历史榜，支持自定义昵称）；火箭/炸弹/彩球合成与双道具超级爆破；冰霜闯关、碎晶粒子、重力回弹、无解重洗、五声音阶连击升调音效 |
| **窑彩辨色** | 竖屏 | 釉面瓷砖立体质感 + `OKLCH` 感知均匀色差；限时冲关与禅意练习双模式；偏浅/偏暗/偏暖/偏冷轮换；失败色差对比标尺、段位印章与色弱辅助纹 |
| **跃门突击** | 竖屏 | 重构为 2.5D 透视《兵团跃门》爽游：3D PBR 微缩蓝甲星兵方阵、射击养门（红翻蓝/倍增/射速）、打油桶换散弹/加特林/穿透激光/追踪导弹/护卫无人机、躲避旋转锯齿、关底多炮台巨型星甲领主 Boss 与宣纸局外金币三项养成 |
| **星环棋** | 竖屏 | 7×7 人机对弈，近格复制、远格跳跃、翻转邻子。首次教学含实战小测，可跳过或重看，支持休闲 / 高手和悔棋 |

## 原生 Android 工程（最终交付）

- 源码目录：`android/`（纯 Java 17 + 原生硬件加速 `Canvas` + `Choreographer` 帧循环 + `SoundPool` 低延迟音效 + `VibrationEffect` 触觉震动，**零 WebView**）。
- 本机离线编译命令（需 JDK 17 与 Android SDK 34）：

```powershell
cd android
gradle --offline --no-daemon assembleDebug
```

产物位于 `android/app/build/outputs/apk/debug/app-debug.apk`；正式签名发布版使用 `gradle --offline --no-daemon assembleRelease`（读取本机 `~/.android/yule-mokuai-signing.properties` 固定签名证书，不入库）。

## 应用内更新与一键发版（jokerx.top）

- 应用内置 [UpdateProvider.java](android/app/src/main/java/com/yulemokuai/game/UpdateProvider.java)，每次启动静默检测 `https://jokerx.top/downloads/yule-mokuai/version.js`，大厅顶栏「更」按钮和「关于」弹窗均可随时手动检查更新；下载后执行大小、SHA-256 与签名证书三重校验再拉起系统覆盖安装。
- 后续发新版时，递增 `android/app/build.gradle` 中的 `versionCode` 与 `versionName`，执行：

```powershell
powershell -ExecutionPolicy Bypass -File tools\publish-release.ps1 -Notes @("更新说明1", "更新说明2")
```

脚本会自动离线编译正式签名 APK、校验固定签名指纹、生成 `version.js`、创建/更新 GitHub Release，并触发 `jokerx.top` 自托管 Runner 镜像同步至宝塔服务器与公网验签。

## 网页版交互预览

```powershell
python -m http.server 8765 --bind 127.0.0.1 --directory web
```

打开 `http://127.0.0.1:8765/` 即可试玩大厅、双模式【琉璃消消】、【窑彩辨色】及横屏四人【星海四舰】。星环棋可在大厅第二排进入，或直接访问 http://127.0.0.1:8765/#ring 。

## 素材与音效重生成

```powershell
python art/generate_assets.py
python art/ring_assets.py
```

脚本使用 Python 与 Pillow 同步输出宣纸纹、胡桃木案几纹、超采样抗锯齿五色琉璃与道具贴图、应用图标及 15 段合成 WAV 音效至 `web/` 与 `android/app/src/main/res/`。

## 许可与开源素材致谢

- 代码及项目自制美术、音效资源采用 MIT 许可。
- 网页端 WebGL 特效渲染引擎使用离线打包的 [PixiJS v8](https://pixijs.com/)（MIT License）。
- 粒子与战斗特效贴图（`vfx_*.png`）精选自 [Kenney Particle Pack](https://kenney.nl/assets/particle-pack)（CC0 1.0 Public Domain），经亮度转透明通道与复古星图矿物色板重映射后用于双端加色辉光合成。
