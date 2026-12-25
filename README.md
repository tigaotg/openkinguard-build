# OpenKinGuard · 亲友守护

**一个开源、公益、隐私优先的亲友互助与安全守护项目。**

**An open-source, public-interest, privacy-first platform for mutual family care and safety.**

**[下载测试 APK / Download test APK](https://github.com/tigaotg/openkinguard-build/releases/download/v0.11.0-family-guard-test/OpenKinGuard-0.11.0-family-guard-test.apk)** · [发布页 / Release](https://github.com/tigaotg/openkinguard-build/releases/tag/v0.11.0-family-guard-test) · [SHA-256 校验 / Checksums](https://github.com/tigaotg/openkinguard-build/releases/download/v0.11.0-family-guard-test/SHA256SUMS.txt)

> 开发测试版，不能作为正式稳定版使用。 / Development preview, not a production release.

[中文](#中文) · [English](#english) · [Actions](https://github.com/tigaotg/openkinguard-build/actions) · [0.11.0 Release Notes](RELEASE_NOTES_0.11.0.md) · [License](LICENSE)

| | |
| --- | --- |
| Android | `0.11.0-family-guard` (versionCode 78) |
| OpenWrt relay | `0.3.8` |
| Status / 状态 | Development preview / 开发测试阶段 |
| Verified / 已验证 | 339 JVM tests; Android 10 & 16 emulator smoke tests |
 
---

## 中文

### 1. 项目是什么？

OpenKinGuard（亲友守护）希望让家人、朋友、老年人和其他需要帮助的人，在遇到紧急情况、身体不适、外出失联或设备使用困难时，更容易联系到自己信任的人。

我们希望构建的不是一个监控家人的工具，而是一个由用户自主授权、能够互相提供帮助、尽可能不依赖商业平台的开放式安全基础设施。

- **公益与开源：** 基础守护能力以公益开源为方向，让用户可以自行运行、审查和改进软件。
- **互助而非单向监控：** 同一个 Android 应用即可作为求助者或帮助者；每段关系的权限独立设置，可以双向互助。
- **自主部署：** 不强制注册中央账号，不以官方云服务器为必要依赖。家庭路由器、自有电脑或服务器可以承担私人通信中继。
- **隐私优先：** 位置、轨迹、健康数据和屏幕协助应遵循明确同意、最小授权、可撤销原则；没有默认开启的隐蔽追踪。
- **持续可拓展：** 将通信协议、业务逻辑和设备适配解耦，逐步支持更多手机、手表、家庭节点及社区维护的适配器。

### 2. 当前已经实现什么？

以下是当前源码中已有的能力。**已实现不等于经过真实环境充分验证，也不等于正式稳定版。** 测试范围见下一节。

| 功能模块 | 已实现能力 | 当前边界 |
| --- | --- | --- |
| 身份、绑定与授权 | 设备身份和公钥指纹；二维码、局域网及远端邀请；同家庭节点发现；明确接受邀请、核对安全码；按关系、方向及能力授权或撤销 | 只有获授权的关系才能使用相应能力 |
| SOS 与报平安 | 本地求助、报平安、签名事件、发送重试、回执、处理及关闭求助；多成员互助框架；系统电话或短信入口 | 设备回执不是人已读或救援到达的证明；尚不自动拨打电话或发送短信 |
| 通信与连接恢复 | LAN 局域网、UDP 直连/P2P、私人 WSS 中继；Nostr 仅作可选发现与信令；失败回退、有界重试、断网恢复、部分 SOS/报平安事件暂存；连接记录和诊断 | 跨运营商、NAT、长时锁屏、低功耗仍需进一步验证 |
| 家庭守护与设备状态 | 独立家人页面；按关系双向配置电量、充电状态、网络类型和最近状态；低电量提醒；手动开启的一小时可停止前台会话 | 默认不收发新守护数据；不自动开启全天候位置共享；约 30 秒尽力采样 |
| 位置、轨迹与地图 | 单独授权位置及会话轨迹；位置精度、更新时间、距离；离线点位总览和轨迹图；可主动跳转外部地图；本人主动记录的轨迹本地加密保存，最多 7 天、2,000 点 | 无内置道路地图；接收的会话轨迹仅在内存中保留；GPS 与跨网传输仍待双机真测 |
| 地点事件与安全提醒 | 到达/离开自定义地点、计划报平安超时提醒；原有失联提醒 | 提醒依赖当前有效数据及守护会话，并非全天候可靠电子围栏；失联不一定表示危险 |
| 本地健康档案 | 加密保存健康资料、病史、就诊及用药记录；服药提醒、紧急医疗说明、附件导入；TXT/CSV/ZIP 导入导出及可选加密备份 | 未默认上传或共享医疗档案；普通导出文件可能是明文；不提供诊断 |
| 智能穿戴 | BLE 扫描、部分标准 GATT 健康服务及本地历史记录，包括心率、血氧、血压、体温、体重等；支持手动数据导入 | 取决于设备是否开放标准服务；并非兼容所有品牌；非持续医疗监护 |
| 授权远程协助 | 用户明确同意的 WebRTC 屏幕共享及会话控制、停止与撤销；签名控制消息；私人中继可辅助信令传输 | 仍依赖 WebRTC 媒体直连；无 TURN 媒体中继；跨网可能建立失败或黑屏；不支持隐蔽录屏 |
| 自建家庭节点 | Python 私人中继，OpenWrt/LuCI 安装与管理界面；二维码入网、管理员审批、设备撤销/恢复/删除；TLS 指纹验证、设备白名单、流量限制及部分离线事件暂存 | OpenWrt 0.3.8 为当前源码版本；不自动暴露 WAN；家庭节点实地稳定性仍需验证 |
| 易用性和诊断 | 简化界面、家人/健康档案/设置入口、系统主题颜色、桌面小组件、连接结果与断线记录 | 不同 Android 厂商后台限制、权限和系统主题仍需兼容性测试 |

#### 安全设计

设备身份使用 Android Keystore、P-256 签名及公钥指纹校验。协议中包含签名、消息时效、重放防护与权限检查；选定的私密业务数据使用 ECDH/AES-GCM 保护，支持的本地敏感记录使用加密存储。公共 Nostr 不承担 SOS、位置、健康或远程协助业务数据转发。

用户可停止分享及撤销授权，但无法远程收回对方已经另行保存或截图的内容。不同通信通路的保护边界有所不同，不能据此宣称所有流量均端到端加密或所有元数据均不可见。

### 3. 当前开发和测试状态

截至 **2026-12-25**，最新 Android 开发版为 **0.11.0-family-guard（versionCode 78）**，支持 Android 10（API 29）及以上的安装目标。

| 验证项目 | 结果 |
| --- | --- |
| JVM 自动化回归 | **339 项通过，0 失败、0 错误、0 跳过**（App 165、核心引擎 70、模拟适配器 5、协议 99） |
| Android 10 / API 29 模拟器 | 安装、冷启动、家人页面、无定位限时会话的服务启动和停止通过 |
| Android 16 / API 36 模拟器 | 同上；另验证拒绝通知权限时启动不崩溃 |
| Android 17 真机与新版双手机互助 | 待验证 |
| 跨运营商实时状态、移动轨迹、长时锁屏、72 小时运行和耗电 | 待验证 |
| OpenWrt 0.3.8 家庭节点实地运行 | 待验证 |

- [最新版本更新说明](RELEASE_NOTES_0.11.0.md)
- [GitHub Actions 构建与模拟器验证记录](https://github.com/tigaotg/openkinguard-build/actions/runs/51773631043)
- [GitHub Releases 测试 APK（长期下载）](https://github.com/tigaotg/openkinguard-build/releases/download/v0.11.0-family-guard-test/OpenKinGuard-0.11.0-family-guard-test.apk) · [校验文件](https://github.com/tigaotg/openkinguard-build/releases/download/v0.11.0-family-guard-test/SHA256SUMS.txt)
- [独立测试 APK 原始构建产物（如仍在保留期）](https://github.com/tigaotg/openkinguard-build/actions/runs/51773631043/artifacts/17843063948)
- 该次 CI 验证的源码提交：[`5e5f5d5`](https://github.com/tigaotg/openkinguard-build/commit/5e5f5d54b225f41d59c71c466fe62b06953e7b0d)。

测试 APK 采用独立包名及一次性测试签名，不能视为旧 Pilot V4 或其他测试包的同签名升级；并存安装时先停止旧版本后台服务，以免端口冲突。

### 4. 预期最终实现什么？

以下是发展路线，而非已经交付的功能或承诺发布日期；具体设计可根据真机测试及用户反馈调整。

| 方向 | 目标 |
| --- | --- |
| 可靠紧急求助 | 更稳定的 SOS、多人协作、消息确认与失败处理，并探索明确授权和系统允许条件下的电话、短信等备用求助方式 |
| 稳定低功耗连接 | 优化 IPv4/IPv6、跨运营商及 NAT 环境通信、网络切换、熄屏和系统后台恢复；完成长期在线、72 小时和耗电实测 |
| 日常亲友守护 | 在双方自主授权的前提下完善实时位置、行程历史、地图道路底图、移动状态、地点提醒、报平安及灵活的共享期限 |
| 健康与穿戴 | 完善本地健康资料和备份；逐步适配更多标准及品牌手表、手环和健康设备，提升数据质量与可选风险提醒；不代替医疗诊断 |
| 远程互助 | 提升不同网络及机型下远程协助的稳定性、清晰度、会话恢复及易用性，始终保留用户可见的明确授权与停止能力 |
| 去中心化家庭网络 | 让家庭能够自行部署 OpenWrt 路由器、电脑或服务器节点；探索低成本 ESP32 级专用硬件节点（实验方向，尚非可用生产设备） |
| 跨版本兼容 | 持续验证 Android 10–17 及后续版本、不同品牌系统和旧设备；改进权限引导、无障碍、国行及国际设备兼容性 |
| 开放生态与长期维护 | 稳定的签名发布、安装升级、备份迁移、双语文档、标准化接口、外部设备适配器及社区贡献机制 |

完整需求和技术设计请参阅 [需求文档](docs/requirements/) 和 [开发文档](docs/)。

### 5. 源码结构

| 路径 | 职责 |
| --- | --- |
| [app/](app/) | Android 应用、界面与系统服务 |
| [core/model/](core/model/)、[core/contracts/](core/contracts/) | 公共数据模型和接口契约 |
| [core/engine/](core/engine/) | 核心业务逻辑 |
| [adapters/mock/](adapters/mock/) | 模拟设备与测试适配器 |
| [security/protocol/](security/protocol/) | 签名、安全协议和消息校验 |
| [relay/](relay/) | 自托管通信中继 |
| [openwrt-family-relay/](openwrt-family-relay/) | OpenWrt 家庭中继与 LuCI 管理 |
| [.github/workflows/](.github/workflows/) | 云端构建、回归及模拟器验证 |
| [docs/](docs/) | 需求、技术设计和验证说明 |

### 6. 构建、参与和使用

使用 Git 克隆仓库，在具备 JDK 17 和项目 Gradle 配置所要求的 Android SDK 的开发环境中运行：

```bash
git clone https://github.com/tigaotg/openkinguard-build.git
cd openkinguard-build
./gradlew :core:engine:test :adapters:mock:test :security:protocol:test :app:testDebugUnitTest
```

实际 APK 构建、测试签名和模拟器配置请参考 [GitHub Actions](.github/workflows/)；本地构建需自行配置所需签名材料。OpenWrt 部署请参考 [安装与设计说明](openwrt-family-relay/README_安装与设计说明.txt)。

欢迎提交 Issue、复现步骤、机型和系统版本、脱敏日志、接口建议及代码贡献。请勿公开私钥、真实定位轨迹、医疗档案或家庭成员敏感信息。参阅 [贡献指南](CONTRIBUTING.md)。

Android 项目采用 **GPL-3.0-only**；独立中继组件计划采用 AGPL-3.0-only，具体以相应许可证说明为准。第三方依赖继续遵循其各自许可证。参阅 [LICENSE](LICENSE) 和 [COPYING](COPYING)。

**免责声明：** OpenKinGuard 目前是开发测试项目，不是经认证的医疗设备或专业应急救援系统。请勿作为唯一紧急联络、医疗监护或人身安全保障手段。

---

## English

### 1. What is OpenKinGuard?

OpenKinGuard aims to help family members, friends, older adults and people who may need assistance reach someone they trust during emergencies, illness, unexpected loss of contact or difficulties using a device.

The goal is not a tool for monitoring people without their consent, but an open, user-controlled safety infrastructure for mutual assistance, with as little dependence on commercial platforms as possible.

- **Public-interest and open source:** Keep the foundation open for users to run, inspect and improve.
- **Mutual assistance rather than one-way surveillance:** The same Android app can be used both to request and provide help; permissions are set independently for each relationship and direction.
- **Self-hosting:** No mandatory central account or official cloud server. A family router, personal computer or server can serve as a private communications relay.
- **Privacy first:** Location, journeys, health records and screen assistance require explicit consent, least-privilege access and revocation. Covert tracking is not enabled by default.
- **Extensibility:** Separate communications protocols, application logic and device adapters to support more phones, wearables, household nodes and community-maintained integrations over time.

### 2. What is implemented today?

These capabilities exist in the current source code. **Implementation does not mean fully verified real-world reliability or production readiness.** See the next section for the actual test coverage.

| Module | Implemented capabilities | Current limitations |
| --- | --- | --- |
| Identity, pairing and permissions | Device identity and public-key fingerprints; QR, LAN and remote invitations; discovery through the same family relay; explicit invitation acceptance and safety-code verification; per-relationship, directional permissions and revocation | Only authorized relationships can access the corresponding capabilities |
| SOS and check-ins | Local SOS, check-ins, signed events, retries, acknowledgements, handling and closing requests; a mutual-assistance framework for multiple members; system phone/SMS entry points | A device receipt is not proof that a person has read a message or that help has arrived; no automatic calls or SMS |
| Communications and recovery | LAN, direct UDP/P2P, private WSS relays; optional Nostr for discovery and signaling only; fallback, bounded retries, reconnect, temporary queuing of eligible SOS/check-in events; connection diagnostics and records | More testing is required across carriers, NAT, prolonged screen-off operation and low-power conditions |
| Family care and device status | Dedicated family screen; per-relationship, bidirectional selection of battery, charging, network type and recent status; low-battery reminders; manually started, stoppable one-hour foreground sessions | New family data is neither sent nor received by default; no automatic all-day location sharing; best-effort sampling around every 30 seconds |
| Location, journeys and maps | Separately authorized location and session tracks; accuracy, update age and distance; offline relative-position overview and track plots; optional external map launch; locally encrypted, voluntarily recorded personal tracks, capped at seven days and 2,000 points | No built-in road basemap; received session tracks are kept only in memory; GPS and cross-network transfer still require two-device field tests |
| Place events and safety reminders | Arrival/departure events for custom places, missed scheduled check-in reminders and existing loss-of-contact reminders | Reminders depend on valid data and an active session; not a reliable always-on geofencing service; loss of contact does not necessarily mean danger |
| Local health records | Encrypted health profile, history, visits and medication records; medication reminders, emergency medical information and attachment import; TXT/CSV/ZIP import/export and optional encrypted backups | No default upload or sharing of medical records; ordinary exports may be plaintext; no diagnosis |
| Wearables | BLE scanning, selected standard GATT health services and local history, including heart rate, SpO2, blood pressure, temperature and weight; manual data import | Availability depends on the device's exposed services; not universal brand support or continuous medical monitoring |
| Consent-based remote assistance | Explicitly approved WebRTC screen sharing and session controls, stop/revoke actions, signed control messages and private-relay-assisted signaling | Media requires WebRTC connectivity; no TURN media relay; cross-network sessions may fail or show a black screen; no covert screen capture |
| Self-hosted household nodes | Private Python relay and OpenWrt/LuCI installation and management; QR enrollment, administrator approval, revoke/restore/delete devices; TLS fingerprint checks, allowlists, rate limits and temporary queuing of eligible offline events | OpenWrt 0.3.8 is the current source version; no automatic WAN exposure; real-world relay stability remains to be verified |
| Usability and diagnostics | Simplified UI; family, health records and settings; system theme colors, home-screen widgets, connection outcomes and disconnection records | Manufacturer-specific background restrictions, permissions and system themes still need compatibility tests |

#### Security approach

Device identity uses Android Keystore, P-256 signatures and public-key fingerprint verification. Protocols include signatures, expiry, replay protection and permission checks; selected private payloads use ECDH/AES-GCM, and supported sensitive local records use encrypted storage. Public Nostr does not carry SOS, location, health or remote-assistance application payloads.

Users can stop sharing and revoke permissions, but cannot remotely recover information already separately saved or captured by a recipient. Security boundaries vary by transport; the project does not claim that every packet is end-to-end encrypted or that all metadata is hidden.

### 3. Development and test status

As of **2026-12-25**, the latest Android development preview is **0.11.0-family-guard (versionCode 78)**, targeting installation on Android 10 (API 29) and newer.

| Verification | Result |
| --- | --- |
| JVM automated regression | **339 passed; 0 failures, 0 errors, 0 skipped** (165 app, 70 core engine, 5 mock adapter, 99 protocol) |
| Android 10 / API 29 emulator | Installation, cold start, family navigation and foreground-service start/stop for a timed session without location passed |
| Android 16 / API 36 emulator | Same checks passed, plus startup without a crash when notification permission is denied |
| Android 17 physical device and new-version two-phone assistance | Pending |
| Cross-carrier live status, GPS tracks, prolonged screen-off operation, 72-hour endurance and power consumption | Pending |
| OpenWrt 0.3.8 on a physical household node | Pending |

- [Latest release notes](RELEASE_NOTES_0.11.0.md)
- [GitHub Actions build and emulator validation](https://github.com/tigaotg/openkinguard-build/actions/runs/51773631043)
- [GitHub Releases test APK (permanent release download)](https://github.com/tigaotg/openkinguard-build/releases/download/v0.11.0-family-guard-test/OpenKinGuard-0.11.0-family-guard-test.apk) · [Checksums](https://github.com/tigaotg/openkinguard-build/releases/download/v0.11.0-family-guard-test/SHA256SUMS.txt)
- [Original standalone test APK artifact (while retained)](https://github.com/tigaotg/openkinguard-build/actions/runs/51773631043/artifacts/17843063948)
- Source commit validated by that CI run: [`5e5f5d5`](https://github.com/tigaotg/openkinguard-build/commit/5e5f5d54b225f41d59c71c466fe62b06953e7b0d).

The standalone test APK uses a distinct package name and a one-off test signature. It is not a same-signature upgrade for older Pilot V4 or other test packages. If versions are installed alongside one another, stop the old background service before launching the new version to avoid port conflicts.

### 4. What do we ultimately want to achieve?

This is a development roadmap, not a list of delivered features or committed release dates. Designs may evolve based on physical-device testing and user feedback.

| Area | Goal |
| --- | --- |
| Reliable emergency assistance | More robust SOS delivery, coordination among helpers, acknowledgement and failure handling; explore backup calls and SMS only with explicit authorization and operating-system support |
| Stable, low-power connectivity | Improve IPv4/IPv6, cross-carrier and NAT connectivity, network switching, screen-off operation and background recovery; validate long-running connections, 72-hour endurance and battery consumption |
| Everyday family care | Improve consensual live location, journey history, road basemaps, movement status, place reminders, check-ins and flexible sharing durations |
| Health and wearables | Improve local records and backups; progressively integrate more standards, watch and band brands, and health devices; improve data quality and optional risk reminders without replacing medical diagnosis |
| Remote assistance | Improve reliability, screen clarity, session recovery and usability across networks and devices, while maintaining visible consent and the ability to stop |
| Decentralized family network | Allow families to deploy nodes on OpenWrt routers, computers and servers; explore low-cost ESP32-class dedicated hardware nodes (experimental, not production-ready) |
| Version compatibility | Continuously validate Android 10–17 and later, manufacturer variants and older devices; improve permission guidance, accessibility and regional device compatibility |
| Open ecosystem and maintenance | Stable release signing, upgrades, backup migration, bilingual documentation, standard interfaces, external device adapters and community contribution |

See the [requirements](docs/requirements/) and [technical documentation](docs/) for detailed design and project scope.

### 5. Source layout

| Path | Responsibility |
| --- | --- |
| [app/](app/) | Android application, UI and system services |
| [core/model/](core/model/), [core/contracts/](core/contracts/) | Shared data models and interfaces |
| [core/engine/](core/engine/) | Core business logic |
| [adapters/mock/](adapters/mock/) | Mock devices and test adapters |
| [security/protocol/](security/protocol/) | Signatures, security protocols and message validation |
| [relay/](relay/) | Self-hosted communications relay |
| [openwrt-family-relay/](openwrt-family-relay/) | OpenWrt family relay and LuCI management |
| [.github/workflows/](.github/workflows/) | Cloud builds, regression and emulator verification |
| [docs/](docs/) | Requirements, technical design and validation |

### 6. Building, contributing and using the project

Clone the repository with Git and run the following in a development environment with JDK 17 and the Android SDK required by the project's Gradle configuration:

```bash
git clone https://github.com/tigaotg/openkinguard-build.git
cd openkinguard-build
./gradlew :core:engine:test :adapters:mock:test :security:protocol:test :app:testDebugUnitTest
```

See [GitHub Actions](.github/workflows/) for APK build, test signing and emulator configuration. Local builds require the applicable signing configuration. For OpenWrt deployment, see the [installation and design guide (Chinese)](openwrt-family-relay/README_安装与设计说明.txt).

Issues, reproducible bug reports, device and OS compatibility feedback, sanitized logs, interface suggestions and code contributions are welcome. Please do not publish private keys, real location histories, medical records or sensitive information about family members. See [CONTRIBUTING.md](CONTRIBUTING.md).

The Android project is licensed under **GPL-3.0-only**. The standalone relay is intended to use AGPL-3.0-only; refer to its applicable license notices. Third-party dependencies remain subject to their own licenses. See [LICENSE](LICENSE) and [COPYING](COPYING).

**Disclaimer:** OpenKinGuard is currently a development and testing project, not a certified medical device or professional emergency-response service. Do not rely on it as the sole means of emergency communication, medical monitoring or personal safety.

---

### Development history / 开发历史

Previous version notes remain in this repository and its Git history. / 旧版更新说明及原 README 均保留在仓库 Git 历史中。

[Previous README / 历史 README](https://github.com/tigaotg/openkinguard-build/blob/827912e169e4c633a7fa1b36adfb226bb30641e3/README.md) · [0.11.0](RELEASE_NOTES_0.11.0.md) · [0.10.5](RELEASE_NOTES_0.10.5.md) · [0.10.0](RELEASE_NOTES_0.10.0.md)
