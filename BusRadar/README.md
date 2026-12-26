<p align="center"><img src="docs/icon.png" width="120" alt="公交雷达图标"></p>

<h1 align="center">公交雷达 BusRadar</h1>

<p align="center">一个使用「车来了」同源实时数据的 Android 公交到站预报 App（Kotlin + 原生 View）</p>

<p align="center">
  <img src="https://img.shields.io/badge/Platform-Android%207.0%2B-3DDC84?logo=android&logoColor=white" alt="Android 7.0+">
  <img src="https://img.shields.io/badge/Kotlin-1.9.22-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin">
  <img src="https://img.shields.io/badge/minSdk-24-blue" alt="minSdk 24">
  <img src="https://img.shields.io/badge/version-1.4.0-orange" alt="1.4.0">
</p>

---

## 功能

| 功能 | 说明 |
| --- | --- |
| 附近站点 | 定位后列出周边站点（含距离），每个站点直接显示经过线路的最近 1–2 班车、还有几站、拥挤度 |
| 实时到站 | 分钟级 ETA、剩余站数、等待发车 / 不在运营时间状态，默认 15 秒自动刷新（可改 10/30/60 秒） |
| 站点实时看板 | 某站全部经过线路的实时到站；每条线路给出「最近」「后一辆」两辆车，各带距本站米数、还有几站、预计分钟 |
| 线路详情 | 线路名、方向、首末班、票价、站数；完整站点列表，**每站站名后紧跟到站分钟数**，车辆所在站点标「车辆在此」 |
| 站内就地展开 | 在线路详情里点某个站名，该行下方就地展开这一站最近两辆车（距离 / 站数 / 时间），再点收起，每 15 秒自动刷新 |
| 方向切换 | 一键切换去程/返程（对应另一条 lineId） |
| 线路搜索 | 按线路号或站点名搜索 |
| 收藏 | 收藏站点与线路，收藏页显示在线车辆数、离你最近的车距或最快到站时间 |
| 到站提醒 | 线路详情每行右侧铃铛设「提前 1/2/3 站提醒」，前台服务后台轮询，快到站时通知栏 + 震动 |
| 城市切换 | 内置 490+ 城市列表，支持中文/拼音筛选；未手动选城市时按坐标逆地理自动识别 |
| 无 GMS 可用 | 定位只用系统 `LocationManager`，不依赖 Google Play 服务 |

### 关于「时间未知」的处理

车来了对部分车次不返回到站时间（`travelTime = -1`），尤其是排队的第二辆车。App 采用三级兜底：

1. 上游 `travelTime`（最准）；
2. 同一辆车在线路详情接口里的分段预估 `travels[站序]`；
3. 都没有时用 `distanceToDest` ÷ 城市公交平均车速 **19 km/h**（含进出站与红灯）估算，显示为 **`≈24分钟`** 并转灰，界面注明「≈ 为按距离估算」。

只有连距离都没有时才显示「时间未知」。

### 关于站序异常

上游对刚发车、尚未匹配站序的车会给 `order = 0`，此时用「目标站序 − 车辆站序」会算出「距本站 684 米 · 还有 30 站」这种自相矛盾的结果。本项目的处理是：**站序不可信时只显示距离、不显示站数**，到站提醒也相应退化为「测到 2 分钟内到站即提醒」。

---

## 数据来源与实现原理

车来了没有个人开放 API，本项目使用其**微信小程序前端接口**（`https://web.chelaile.net.cn`），实现都集中在 [`ChelaileApi.kt`](app/src/main/java/cn/busradar/app/data/ChelaileApi.kt)：

- **签名**：全部参数按 `"k"="v"` 用 `&` 拼接，追加固定盐后取 MD5 小写 hex，作为额外参数 `cryptoSign`；
- **加密**：返回体含 `encryptResult` 时用 AES-256-ECB 解密（PKCS5Padding），外层可能是 `{"jsonr":{"data":…}}` 或 `{"data":…}`；
- **伪装**：请求头需带小程序 UA（含 MicroMessenger / XWEB）与 `Referer: https://servicewechat.com/...`，否则上游返回 400。

已对接的接口：

| 用途 | Endpoint | 关键参数 |
| --- | --- | --- |
| 城市列表 | `/wwd/ncitylist` | 无 |
| 附近站点 | `/api/bus/stop!encryptedHomePage.action` | `cityId`、`lat/lng`、`type=5` |
| 站点详情 | `/api/bus/stop!encryptedPhyStnDetail.action` | `cityId`、`physicalStId`、`namesakeStId` |
| 线路详情 | `/api/bus/line!encryptedLineDetail.action` | `lineId` |
| 搜索 | `/api/bus/query!nSearch.action` | `key`、`supportPhyStn=true` |
| 坐标逆地理 | `/api/transfer/transit!getLocationByGps.action` | `lat/lng`，取 `regeocode.addressComponent.city` |

站点详情里每辆车带 `distanceToDest`（到本站米数）、`travelTime`（秒）、`order`、`targetOrder`，这正是「最近一辆 / 后一辆」的数据基础。

---

## 构建

### 环境

- JDK 17
- Android SDK：`platforms;android-34`、`build-tools;34.0.0`
- 首次构建建议联网（要下依赖）

### 步骤

```bash
git clone <你的仓库地址> BusRadar
cd BusRadar

# 1. 指向本机 SDK（也可以不建此文件，改用 ANDROID_HOME 环境变量）
echo "sdk.dir=$HOME/Android/Sdk" > local.properties

# 2. 编译调试包
./gradlew assembleDebug
# 产物 app/build/outputs/apk/debug/app-debug.apk

# 3. 打正式包（需要自己的签名，见下一节）
./gradlew assembleRelease
```

### 签名

仓库**不包含**签名文件与密码。打 release 包前：

```bash
# 生成自己的签名库
keytool -genkeypair -v -keystore keystore/busradar.jks \
        -alias busradar -keyalg RSA -keysize 2048 -validity 10000

# 复制模板并填入密码
cp keystore.properties.example keystore.properties
```

`keystore.properties` 与 `keystore/` 都已被 `.gitignore` 排除；没有它们时 release 会退回 debug 签名，依然可以编译出可安装的包。

### 测试

```bash
./gradlew testDebugUnitTest
```

共 12 项，分三类：

- `SmokeTest`（6 项）：Robolectric 冒烟测试，验证各页面布局、主题、Fragment、ViewBinding 与站点行展开面板的绑定；
- `FmtTest`（3 项）：估算逻辑单测（上游优先 / 距离兜底 / 无数据仍显示未知），**离线可跑**；
- `ApiTest` + `StopBoardTest`（3 项）：真实接口联调，**需要联网**，断言基于商丘（`cityId=031`）的 16 路数据，上游数据变化时可能失败，属预期。

---

## 目录结构

```
BusRadar/
├── app/src/main/java/cn/busradar/app/
│   ├── BusRadarApp.kt          Application，统一初始化 Repo
│   ├── data/
│   │   ├── ChelaileApi.kt      接口客户端：签名、AES 解密、全部 endpoint
│   │   ├── Models.kt           数据模型与 JSON 解析
│   │   └── Repo.kt             城市 / 刷新间隔 / 收藏 / 定位缓存
│   ├── ui/
│   │   ├── MainActivity.kt     底部导航（附近 / 收藏 / 设置）
│   │   ├── NearbyFragment.kt   附近站点
│   │   ├── StopDetailActivity.kt   站点实时看板（最近 + 后一辆）
│   │   ├── LineDetailActivity.kt   线路详情 + 站内就地展开
│   │   ├── SearchActivity.kt   线路 / 站点搜索
│   │   ├── FavoritesFragment.kt、SettingsFragment.kt、CityPickerActivity.kt
│   │   └── Nav.kt、LineRow.kt  跳转与线路行复用
│   ├── service/ArrivalWatchService.kt   到站提醒前台服务
│   └── util/
│       ├── Fmt.kt              ETA / 距离 / 剩余站数格式化与估算
│       └── LocationHelper.kt   系统 LocationManager 定位
├── app/src/test/java/cn/busradar/app/   冒烟测试、接口测试、估算单测
├── gradle/ + gradlew + gradlew.bat      Gradle Wrapper 8.2
├── keystore.properties.example          签名配置模板
└── .github/workflows/build.yml          CI：push 后自动编译 debug 包
```

---

## 已知限制

- **没有地图**：未接入高德/腾讯地图 SDK（避免额外 Key 与体积），车辆位置用站点列表表达；
- **没有换乘规划、扫码乘车、地铁图、线路公告、历史记录、天气**；
- 到站时间与距离均为上游预测值，受路况影响会有偏差，赶末班车请留余量；
- 接口无官方文档、未公开授权，随时可能变更或限流，失效时需改 `ChelaileApi.kt`。

---

## 免责声明

- 本项目仅用于**个人学习与自用**，请勿商用、二次分发或大规模抓取，避免给上游服务造成压力；
- 数据与接口的一切权利归「车来了」及其运营方所有，本项目与其无任何关联，也未获得其授权；
- 代码按 MIT 协议开源（见 [LICENSE](LICENSE)），使用产生的任何后果由使用者自行承担。
