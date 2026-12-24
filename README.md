# OpenPay · 液体玻璃银行卡管理

OpenPay 是一个 **Kotlin + Jetpack Compose** 的本地优先银行卡管理 Android 应用：管理信用卡、借记卡、虚拟卡，使用 Haze 半透明玻璃面板、冷雾环境光与轻量动效，默认完全离线。包名 `app.openpay.wallet`，`minSdk 26` / `targetSdk 36`。

设计文档：[架构与目录](docs/ARCHITECTURE.md) · [安全边界与限制](docs/SECURITY.md) · [视觉方向](docs/UI_DIRECTION.md)

## 当前状态

| 项目 | 结果 |
|---|---|
| `:app:assembleDebug` | **通过**。当前环境用 JDK 21.0.2 + Gradle 8.14.3 + Android SDK 36 编译，debug APK 已生成。 |
| JVM 单元测试 | **66 项通过，0 失败**：`core:domain` 32、`core:data` 23、`core:security` 6、`ui:designsystem` 5。 |
| `app` / 两个 `feature` 模块的单元测试 | `NO-SOURCE`（尚无自带用例）。 |
| Android 设备或模拟器运行 | **未验证**。Keystore 实际生成、BiometricPrompt、Credential Manager、Haze 渲染、截图防护与系统剪贴板均未在真机上验收。 |
| Release / R8 构建 | **未验证**。 |

调试产物：执行 `./gradlew :app:assembleDebug` 后生成在 `app/build/outputs/apk/debug/app-debug.apk`（构建目录不入库）。它使用 debug 签名，不能用于发布。测试报告位于各模块 `build/test-results/`；测试 XML 已汇总核对为 66/0/0。

## 已实现内容

- **卡包主页**：按卡种筛选、本地搜索、卡片直立堆叠与流畅展开、浮动添加按钮；空状态有引导。
- **添加 / 编辑**：卡号格式化、Luhn 校验、配置驱动的卡组织 / 发卡行 / 卡种识别；实时卡面预览；自定义本地图片选择、按 1.586:1 居中裁剪并加密保存；CVV 独立掩码面板按卡组织/规则 `cvvLength` 显示 3 或 4 位（示例含 American Express 4 位）。保存或 TOTP 绑定的诊断提示只含失败阶段与异常类型（仅类名，不含卡号、CVV、密钥或异常原文），可选择并一键复制，不会把失败误报为成功。
- **卡详情**：通过系统高强度生物识别或 TOTP 动态码二次确认后，展示完整卡号与有效期 **15 秒**；复制完整卡号同样需要二次确认，成功后 30 秒倒计时清理剪贴板；离开详情或进入后台立即清理。
- **配置驱动**：卡种、卡组织、发卡行、BIN 区间、主题色板全部在 JSON 中；卡面回退由 `CardThemeResolver` 决定，顺序为自定义图片 → 发卡行主题（可叠加上游公开图）→ 卡组织主题 → fallback。
- **安全与认证页**：Passkey 区（适配系统 Credential Manager，后端未配置时明确禁用）、Google Authenticator 兼容 TOTP 的生成 / `otpauth` 导入 / 图片二维码识别 / 6 位码绑定 / 轮换 / 解绑、待确认手动密钥**一键复制**（30 秒后或离开/进入后台/取消时清理剪贴板）、动态码错误与加密保存失败分开提示、本地生物识别开关、完全离线、BIN 查询开关、在线卡面开关、防截屏开关、清除公开卡面缓存、生物识别解锁入口。
- **隐私**：默认完全离线、默认 `FLAG_SECURE`、禁止备份与明文流量；进入后台时显示不透明遮罩并锁定（仅在配置了认证因素时）；`onStop` 清理 CVV、剪贴板与未完成的 TOTP 临时数据；离开相关页面、取消绑定或轮换/解绑也会清理对应临时数据和剪贴板副本。
- **玻璃样式**：`GlassSurface` 基于 Haze 1.6.10 的 `hazeEffect` / `hazeSource`，配合高光细描边与半透明冷色；`rememberGlassTier()` 在 API < 31 或低内存设备降级为不透明磨砂样式，布局和功能不变。

## 快速开始

要求：JDK 17 或以上、Android SDK Platform 36、Gradle 8.14.3（仓库已含 wrapper）。首次构建需要下载依赖。

```bash
# 在本目录执行；Windows 可用 gradlew.bat
./gradlew :app:assembleDebug
```

- 仓库镜像写在 `settings.gradle.kts`（阿里云优先，再回退 Google / Maven Central）；运行时网络行为不受镜像影响。
- Wrapper 默认从 `services.gradle.org` 获取 Gradle；若所在网络无法访问，可在 `gradle/wrapper/gradle-wrapper.properties` 换成可访问的镜像，或使用本机 Gradle 8.14.3 命令：`gradle :app:assembleDebug`。
- 本机若无法写入用户目录下的 `~/.android/debug.keystore`，可以指定已有调试密钥：`-Popenpay.debugKeystore=/绝对路径/debug.keystore`（读取的是 `rootProject` 下的相对/绝对路径；密钥需为 `androiddebugkey` 调试证书，store/key 密码均为 `android`）。这只影响 debug 签名，不涉及发布签名或任何生产凭据。正常环境不需要此属性。

运行单元测试：

```bash
./gradlew :core:domain:test :core:security:testDebugUnitTest \
  :core:data:testDebugUnitTest :ui:designsystem:testDebugUnitTest
```

## 可选的联网配置

两个网络动作**默认不启用**：完全离线默认开、BIN 查询默认关、在线发卡行卡面默认关，而且默认地址为空（空即禁用）。只有同时关闭完全离线、打开对应开关，并在构建时提供地址，才会联网。

```bash
./gradlew :app:assembleDebug \
  -Popenpay.binLookupUrl=https://your-broker.example/v1/bin \
  -Popenpay.issuerArtBaseUrl=https://public-cdn.example/card-art
```

接入约定（详见 `core/data/.../network/`）：

- `binLookupUrl`：收到 `POST`，`Content-Type: application/json`，请求体只有 `{"bin":"12345678"}`（输入中只保留 6–8 位数字、至多发前 8 位）；响应可选字段 `schemeId`、`kindId`、`issuerId`、`issuerName`，响应上限 8 KB。服务端返回的 `schemeId` / `kindId` 只有在本地目录中存在才被采纳，否则保留本地判断。你还需要实现并部署这个代理服务；仓库不含第三方 BIN 服务、密钥或真实数据。
- `issuerArtBaseUrl`：收到 `GET {base}/{issuerId}`；只接受 `image/*` 且带 PNG / JPEG / WebP 魔数、≤ 512 KB 的图片。`issuerId` 仅允许 `[A-Za-z0-9_-]{1,64}`。公开图片以明文缓存在应用 `cacheDir` 中 7 天，可手动清理。
- 两者都只接受 HTTPS，拒绝 URL 中的用户名/密码，不跟随重定向，不自动重试；连接/读/写超时 4 秒、整体 6 秒；失败时保留本地结果 / 旧缓存 / JSON 主题。

## 你需要知道的能力边界

1. **Passkey 默认未启用**：`CredentialManagerPasskeyGateway` 调用真实的 `CredentialManager.createCredential()` / `getCredential()`，`PasskeyAuthProvider` 负责与依赖方后端编排；但仓库没有后端，`AppContainer` 装配的是 `UnconfiguredPasskeyBackend`，界面会显示“待配置”，不会伪造通过。要启用需要实现 `PasskeyBackend`（生成注册/登录选项、校验 WebAuthn 响应）并在 `AppContainer` 替换，同时配置受信任的 RP 域名与 Digital Asset Links。
2. **生物识别是应用级闸门，不是密钥解锁**：只允许 `BIOMETRIC_STRONG`，不支持图案/PIN 设备凭据回退（避免降低强度）。卡片/TOTP 的 Keystore 密钥没有绑定用户认证，解锁后列表与自动识别才可用。已 root、被调试或系统被攻破的设备不在防护范围内。
3. **TOTP 是标准 TOTP 绑定**：可扫描应用内生成的二维码或手动录入到 Google Authenticator；应用不读取 Authenticator 的账号数据，也不代替 Google 账号登录。绑定/轮换的待确认密钥与二维码链接在内存 UI 状态中短暂存在（显示二维码需要），取消、离开或进入后台后清理；Java 字符串无法保证内存擦除。已确认的密钥单独加密落盘。在绑定/轮换页面点击“一键复制手动密钥”是可选操作：应用将手动密钥作为敏感剪贴板内容写入，倒计时 30 秒，到点、再次复制、取消/确认、离开安全页或进入后台时仅在内容仍归应用所有时清除；Android 12 及以下其他应用可能在清除前读取，系统剪贴板/输入法的行为由设备厂商决定，详见安全文档。
4. **Gate 是示例**：`card_catalog.json` 中 `489900–489999` 的 Gate 规则标记 `sample: true`，是**虚构示例**，不代表真实 Gate 卡 BIN；接入真实规则前请替换。Visa / Mastercard / 银联本地规则仅用于演示，不保证覆盖全部真实 IIN。
5. **本机识别不等于发卡行认证**：输入卡号只说明通过格式/Luhn 与本地规则；应用不提供转账、支付、余额或虚拟卡发行能力，也无法在“CVV 不落盘、不联网”的前提下校验 CVV，它只是会随手势/页面清理的临时输入面板。CVV 输入槽位数为 3 或 4 位，由卡组织 `cvvLength` 与可选的 BIN 规则 `cvvLength` 配置决定。
6. **防截屏开关的边界**：首页可关闭 `FLAG_SECURE`；CVV 输入、添加/编辑、卡详情、安全设置及锁定状态始终强制开启。`onPause` 立即盖上不透明原生遮罩，但系统最近任务缩略图的时序仍由 Android 决定，推荐保持默认开启。
7. **二维码导入方式**：目前是生成二维码 + 导入 `otpauth` / 从所选图片本地解码；没有实时相机扫码（因此不需要相机权限），所选图片不保存副本。

进一步的安全模型、字段保护与已知限制见 [docs/SECURITY.md](docs/SECURITY.md)。
