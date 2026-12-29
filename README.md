# RailTrail

轨途（RailTrail）Android 客户端。原生 Kotlin + Jetpack Compose，内置离线路网、车站与车次时刻快照，不依赖在线地图、API Key 或网络。

地图与数据复刻自 [linkboyx/railway-panorama](https://github.com/linkboyx/railway-panorama) 网页版；首页布局与底部四栏导航参考 HamSky 的信息结构，改成了铁路场景：常用车站、当前停靠/下一辆、接下来与实时在途。项目名、应用名与图标为原创，不使用网页版或 HamSky 的品牌素材。

## 功能

- 首页：参考 HamSky 的卡片式首页。设置常用车站（支持城市或单站）后，主卡显示当前最近发车的停靠车辆及其发车倒计时，其余停靠车辆以紧凑卡片列在下方；没有停靠车辆时主卡显示下一辆的到站（或始发发车）倒计时。再往下是订阅车次进度、接下来 24 小时从该站出发的车次与此刻在途列车的车种统计；搜索框可直接搜车次、车站或“北京到上海”
- 车次订阅：车次详情里可选全程或任意区段订阅；主页显示区段进度条，Android 通知栏显示常驻实时进度通知（需要通知权限）
- 底部四栏：首页 / 全景 / 站到站 / 我的
- 实时：全景页打开即显示当前时刻（北京时间）全部在途旅客列车，按车种着色；高缩放级别显示运行方向箭头与车次号
- 任意时间点：拖动时间轴、点时间或日期选择日期时间，查看过去/未来某一时刻的列车分布；支持 1×～3600× 快进播放
- 车次查询与回放：搜索车次（如 `G1`），查看经停站时刻、当前状态和运行进度，一键回放全程或乘车区间，镜头跟随
- 车站时刻：点击或搜索车站（支持拼音首字母，如 `bjn`），查看当天经停车次及到发状态
- 站到站查询：输入城市名查该城市全部车站（与 12306 一致），输入“北京南站”只查这一站；支持车型筛选、按发车/到达/历时排序；直达少时自动给出换乘一次的方案（含同城换站）
- 线路车流：按线路日均通过列车数着色
- 深色/浅色主题（默认浅色）、车种筛选、车次号开关、关于数据
- 我的：常用车站、深色/浅色主题、车次号与线路车流开关、数据范围与来源、隐私说明
- 离线原生地图：Compose Canvas 绘制省界、海岸线、河湖、铁路网、车站、列车与选中径路，无 WebView、无地图 SDK
- 地图性能：底图/路网/车站/标注缓存为位图，仅重绘列车、选中车次径路与交互层；低缩放级别批量绘制列车圆点；拖动时复用缓存位图，镜头停下后再重绘
- 地图布局：紧凑搜索栏（不带重复的品牌行）、按需展开的速度行、较矮的时间轴与详情面板；打开车次/车站面板时隐藏统计卡
- 品牌：原创列车图案图标；默认浅色主题采用 QQ9 风格（背景 #F5F5F7、白卡片、蓝色强调），可切换深色

## 数据

- 快照日期范围与生成时间以应用内“关于数据”为准（当前内置 2026-12-28 ~ 2027-01-11，共 15 天）
- 选择范围之外的日期时，按“同星期几”的时刻推算
- 列车位置按图定时刻表推算，不是实时 GPS：沿铁路径路插值并考虑起步加速与进站减速；晚点、停运、临时调整不会反映

## 技术栈

- Kotlin 2.4 · Jetpack Compose · Material 3
- Gson 流式解析（`JsonReader`），避免把 12 MB 原始 JSON 全部构建成对象树
- 启动索引：预计算车次自然排序键、原始数组索引，避免 JVM 装箱与重复正则；JVM 单元测试加载约 0.24 s
- 原生 Canvas 地图：Web Mercator 投影、预构建线网 Path、屏幕空间标签避让
- 数据模型移植自网页版 `web/js/model.js`，单元测试与网页版输出逐项对照
- GitHub Actions 构建与发布

## 架构

```
app/src/main/java/dev/dariondong/railtrail/
  data/       JSON 加载、数据模型（线路、车站、车次、径路、站到站查询）
  ui/         ViewModel、首页、我的、四栏导航、原生地图、搜索、车次/车站/站到站面板
  util/       北京时间、日期、距离与方位计算
app/src/main/assets/data/   内置数据快照（meta/network/stations/trains/paths/basemap）
```

`RailwayViewModel` 持有时间、选择、镜头和播放状态；后台主循环推进时间并计算所有在途列车位置，`MapView` 用原生 Canvas 叠加底图、线网、列车、选中径路与标签。

## 构建

需要 JDK 17、Android SDK 36、Gradle 8.14.6：

```bash
gradle --no-daemon :app:testDebugUnitTest :app:assembleRelease
```

APK 输出：`app/build/outputs/apk/release/app-release.apk`。未配置签名时 release 使用 debug 签名。

GitHub Actions：[.github/workflows/android.yml](.github/workflows/android.yml)。推送到 `main` 或 PR 会运行测试并产出 APK artifact；推送 `v*` 标签会创建 GitHub Release。

可选的手动模拟器冒烟测试：[.github/workflows/emulator-smoke.yml](.github/workflows/emulator-smoke.yml)（安装 APK、启动、选择常用车站、搜索车次、站到站查询、切换主题与四栏导航并截图）。

## 权限与隐私

- 不申请任何权限，不联网，无统计 SDK
- 所有数据内置在 APK 中，主题与车次号显示偏好只保存在本机
- 不收集、不发送位置、搜索或使用记录

## 已知限制

- 位置为时刻表推算，不是实时运行数据
- 快照外的日期按同星期几推算；调图后需要更新内置数据
- 站到站结果来自已抓取时刻表，余票和票价以 12306 为准
- 少数车次的停站在路网中可定位少于 2 个，无法在地图上显示位置

## 许可与致谢

- 铁路线与车站位置：© OpenStreetMap 贡献者，ODbL 1.0
- 车次与时刻：中国铁路 12306 公开查询接口，仅供个人学习研究
- 网页版与数据快照：[linkboyx/railway-panorama](https://github.com/linkboyx/railway-panorama)
- 底图：cn-atlas、Natural Earth、南海断续线
- 地图字形（网页版）：Noto Sans，SIL Open Font License

应用为原生重写，未包含网页版的 MapLibre GL JS 与 deck.gl 运行时代码。
