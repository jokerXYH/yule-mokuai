# 墨弈游廊（娱乐模块 2.0）

原生 Android 精品休闲与策略卡牌合集，配套 1:1 交互式网页版预览。

已移除旧版 `史莱姆防线`、`记忆翻翻牌`、`方块拼图`、`像素贪吃蛇`，重构为**宣纸水墨 + 胡桃木案几 + 朱文印章**手作风格的三款主打游戏，拒绝廉价霓虹与网页套壳。

![烽火四局横屏预览](preview.png)

## 核心游戏

| 游戏 | 朝向 | 玩法与手感亮点 |
| --- | --- | --- |
| **烽火四局** | 横屏全屏 | 原创重构 4 人身份策略卡牌（一主双反一内）、68 张精简平衡牌堆、10 位魏蜀吴群武将；拟人身份推理 AI；飞牌阻尼、干笔刀光、掠影闪避、重印砸桌、顿帧震屏、濒死边晕 |
| **琉璃消消** | 竖屏 | **点消 + 滑换三消**双模式；火箭/炸弹/彩球合成与双道具超级爆破；冰霜闯关与无尽模式；碎晶粒子、重力回弹、无解重洗、五声音阶连击升调音效 |
| **窑彩辨色** | 竖屏 | 釉面瓷砖立体质感 + `OKLCH` 感知均匀色差；限时冲关与禅意练习双模式；偏浅/偏暗/偏暖/偏冷轮换；失败色差对比标尺、段位印章与色弱辅助纹 |

## 原生 Android 工程（最终交付）

- 源码目录：`android/`（纯 Java 17 + 原生硬件加速 `Canvas` + `Choreographer` 帧循环 + `SoundPool` 低延迟音效 + `VibrationEffect` 触觉震动，**零 WebView**）。
- 本机离线编译命令（需 JDK 17 与 Android SDK 34）：

```powershell
cd android
gradle --offline --no-daemon assembleDebug
```

产物位于 `android/app/build/outputs/apk/debug/app-debug.apk`。

## 网页版交互预览

```powershell
python -m http.server 8765 --bind 127.0.0.1 --directory web
```

打开 `http://127.0.0.1:8765/` 即可试玩大厅、双模式【琉璃消消】、【窑彩辨色】及横屏四人【烽火四局】。

## 素材与音效重生成

```powershell
python art/generate_assets.py
```

脚本使用 Python 与 Pillow 同步输出宣纸纹、胡桃木案几纹、超采样抗锯齿五色琉璃与道具贴图、应用图标及 15 段合成 WAV 音效至 `web/` 与 `android/app/src/main/res/`。

## 许可

代码及项目自制美术、音效资源采用 MIT 许可。
