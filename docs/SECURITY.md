# 安全边界、威胁模型与已知限制

本文只描述当前仓库代码实际实现的控制，以及需要后端或真机才能确认的部分。构建与测试结果见 [README](../README.md)。

## 1. 保护对象与不在范围内的风险

| 保护对象 | 主要控制 |
|---|---|
| CVV | 类型层面不进入存储/网络/ViewModel；按配置显示 3 或 4 位；独立自定义键盘与掩码；`CharArray` 清理；无剪贴板入口 |
| 卡号、有效期、持卡人、备注、发卡行等 | 整条卡片记录用 Android Keystore 中不可导出的 AES-256-GCM 密钥加密；Room 行只保存 ID、密文与更新时间 |
| 自定义卡面图片 | 裁剪后的字节加密后存于应用私有目录；不保留原图 Uri 持久权限 |
| TOTP 密钥 | 独立 Keystore 别名与 AES-GCM 密文文件；生成/导入后先在内存暂存，输入有效动态码才写入；解绑/轮换有独立流程 |
| Passkey 凭证 | 私钥与凭证由系统 Credential Provider 管理；应用只通过 Credential Manager 发起请求，并把 WebAuthn JSON 交给后端接口校验 |
| 剪贴板中的卡号或待确认 TOTP 手动密钥 | 仅由用户显式操作复制（卡号还需二次确认）；Android 13+ 标记敏感；30 秒倒计时；仅清理仍属于本应用的剪贴板内容 |
| 屏幕与最近任务 | 默认 `FLAG_SECURE`；敏感页面与锁定状态强制开启；`onPause` 立即显示不透明原生隐私遮罩 |

**应用单独无法防御**：已 root / 被调试 / 系统或内核被攻破的设备、物理内存取证、恶意无障碍服务或屏幕录制授权、键盘或系统输入法监听、用户主动泄露，以及后端或依赖方服务被攻破。本项目没有 root 检测、Play Integrity / 设备证明、密钥证明、远程吊销或反调试。生产金融场景需要独立安全审计与系统级加固。

## 2. CVV 零落盘红线

实际数据流：

```text
自绘数字键盘（只产生 0..9 的 Int 与指针事件）
  → EphemeralCvvBuffer：固定容量 3..4 的 CharArray（容量由配置驱动的 digitCount 决定）
  → Canvas 七段路径绘制（默认圆点遮罩；按住显示，松开重新遮挡）
  → clear() 将全部槽位填为 '0'
```

- `CardRecord`、`CardDraft`、`CardEntity`（`WalletDatabase.kt`）、`BinLookupRequest`、`CardTheme*`、`AppSettings` 均没有 CVV 字段；`CardRepository.save()` 只接收 `CardRecord`。CVV 不进入 ViewModel、`SavedStateHandle`、剪贴板、日志、网络、Room、DataStore、文件或 Keystore。
- 控件 `MaskedCvvField(digitCount)` 在 `:ui:designsystem` 内部用 `remember(digitCount) { EphemeralCvvBuffer(digitCount) }` 自己持有缓冲区，**没有任何向上提交/读取值的回调**。没有系统键盘/输入法联动；语义只描述“已输入 n 位，默认隐藏”。位数由 `CardSchemeConfig.cvvLength`（默认 3）与可选的 `BinRuleConfig.cvvLength` 决定，目前只允许 3 或 4；配置加载校验会拒绝其他值。`AddEditScreen` 按即将保存的卡组织/命中规则计算位数；位数变化时旧缓冲区随 `remember` 键变化而丢弃，`onDispose` 清理当前缓冲区。
- 数字由 `CharArray` 的槽位值在 Canvas 中绘制为路径，不构造 CVV `String`；`toString()` 固定输出脱敏摘要。
- **清理时机**：离开页面（保存、返回、导航切页触发 `onDispose`）、生命周期 `ON_STOP`（进入后台；系统锁屏通常也会触发）、点“清空”。**松开手指只是重新遮挡，不会清除已输入的数字**；界面与文档已按此修正。
- `MainActivity.onStop` 调用 `OpenPayViewModel.onAppBackgrounded()`：立即取消并清理剪贴板、丢弃尚未确认的 TOTP 临时密钥、在配置了认证因素时重新锁定。CVV 的清理由控件自己的 `LifecycleEventObserver(ON_STOP)` 完成。
- 设计取舍：CVV 不是业务必填项，也不参与保存校验。因为 CVV 不落盘、不联网，应用只能按配置做位数输入提示，不能验证真实 CVV。
- 内存边界：`clear()` 覆盖的是控件持有的数组；JVM/Compose/运行时复制、GC、系统键盘预测或内存转储不由应用保证。已覆盖的单元测试是 `EphemeralCvvBufferTest`（追加、上限、退格、清空、`toString` 脱敏）；没有在真机上做内存取证或完整的生命周期 UI 测试。

## 3. Keystore 与本地加密

| 别名 | 用途 | 明文形态 | AAD |
|---|---|---|---|
| `openpay.card.vault.v1` | 卡片记录 | `CardRecord` JSON（无 CVV） | `card:{uuid}:v1` |
| `openpay.totp.v1` | TOTP 配置 | `StoredTotp` JSON（含 Base32 密钥） | `totp:v1` |
| `openpay.face.v1` | 自定义卡面字节 | 裁剪后的图片字节 | `face:{faceId}:v1`，文件名随机 ID |

- `KeystoreKeyProvider` 用 `AndroidKeyStore` 的 `KeyGenerator` 生成 AES-256 密钥，用途为加解密，模式 GCM、无填充，`setRandomizedEncryptionRequired(true)`。密钥材料不可导出，代码不写入应用文件。
- `AesGcmCipher` 每次 `seal` 调用 `cipher.init(Cipher.ENCRYPT_MODE, key)`，由 Cipher provider 生成新的 96-bit IV，再从 `cipher.iv` 取出写入信封；**不向 AndroidKeystore 密钥传入调用方生成的加密 IV**。这些密钥设置了 `setRandomizedEncryptionRequired(true)`，传入 `GCMParameterSpec` 会抛 `InvalidAlgorithmParameterException`。`open` 则必须使用信封中的 IV 做 `DECRYPT_MODE` 初始化。标签 128-bit；信封为 `version(1) | ivLength(1) | iv(12) | ciphertext+tag`。解密校验长度、版本、IV 与 AAD；失败统一抛 `VaultAccessException`，不把明文或密钥写入异常消息或日志。
- Room 表只保存 `id`、`sealedBlob`、`updatedAt`；卡号、有效期、姓名、标签、备注、识别 ID 都在密文里。没有明文卡号列或卡号索引；搜索、筛选与排序在解锁后的内存列表上完成。`WalletDatabase` 还依赖 Room 自身的 schema/元数据文件，这些不包含卡片明文。
- 自定义卡面写 `filesDir/faces/<randomId>.face`；读取时校验文件名格式与 AAD。删除卡片时同时删对应卡面文件；保存流程在卡片记录写入成功前失败时清理本次新写入的卡面。一旦卡片记录已写入，旧卡面清理失败不会回滚或误报保存失败，也不会删除新卡面。`MAX_FACE_BYTES = 1,500,000`。
- TOTP 写 `filesDir/totp/totp.v1.enc`；保存先写临时文件再替换；读取、解密失败返回无绑定；`unbind()` 删除文件并尝试删除对应 Keystore 别名。
- `AndroidManifest.xml` 设置 `allowBackup="false"`、`fullBackupContent="false"`、`dataExtractionRules`、`usesCleartextTraffic="false"`。密钥不随备份迁移。
- 没有硬编码 KEK、密码或生产密钥。单测用内存 `SecretKeyProvider` 验证 GCM 往返、IV 随机性、错误 AAD/密文/密钥拒绝；**没有 Android 仪器测试**。设备是否把密钥放入 TEE/StrongBox 取决于厂商，代码只请求 Android Keystore，不强制 `setIsStrongBoxBacked(true)` 或硬件证明。
- **密钥没有绑定用户认证**（未使用 `setUserAuthenticationRequired` 或 BiometricPrompt 派生密钥）。解锁后的应用进程只要能调用 Keystore 就能解密；生物识别/TOTP 是应用层的访问闸门与二次确认，不等同于硬件强制密钥解锁。这是为了让用户解锁后列表可用、以及允许部分是独立第二因素而做的权衡。

## 4. 应用解锁、Passkey 与生物识别

### 4.1 解锁策略

- 可用因素：Passkey、已启用的本机生物识别、已绑定的 TOTP。`AppSettings.requiresUnlock` 为任一开关开启。`OpenPayViewModel` 初始化时若需要解锁则 `locked = true`，进入后台 `ON_STOP` 时再次上锁。没有任何因素时不强制锁定，安全页显示当前状态。
- 敏感信息揭示与复制前还要单独做二次确认：配置了 `BIOMETRIC_STRONG` 时可走系统生物识别，否则/也可输入当前 TOTP 码。验证成功后完整卡号与有效期展示 15 秒，倒计时结束、离开详情、`ON_STOP` 或失焦清理临时显示状态。
- TOTP 校验器在内存中记录已成功使用的最高时间步，同一时间步不可重放；重放保护在进程重启后重置，这是本地无状态 TOTP 的固有限制。没有多次失败后的持久化锁定或限速。

### 4.2 Passkey 与 Credential Manager

- `CredentialManagerPasskeyGateway` 是真实系统适配器：创建时调用 `CreatePublicKeyCredentialRequest` → `credentialManager.createCredential(activity, request)`；登录时调用 `GetPublicKeyCredentialOption` → `credentialManager.getCredential(activity, request)`；从系统返回的 `registrationResponseJson` / `authenticationResponseJson` 取结果。异常只映射为取消/不可用/失败，不把异常原文或响应写日志。
- `PasskeyAuthProvider` 是 `AuthProvider` / `PasskeyManager` 实现：先要求 `PasskeyBackend.isConfigured()`，再调用后端 `beginRegistration` / `beginAuthentication` 获取 `requestJson`，经系统网关后把响应与事务 ID 交回后端 `finishRegistration` / `finishAuthentication`，只有后端返回 `Verified` 才成功。
- **仓库默认没有后端**：`AppContainer` 使用 `UnconfiguredPasskeyBackend`，`isConfigured()` 为 false，因此默认构建的 Passkey 卡片显示“待配置”、按钮禁用，不存在本地伪造成功或静默降级为密码。要实际使用 Passkey，需要实现 `PasskeyBackend`（服务端生成挑战、配置 RP ID/来源、校验认证器数据与签名、颁发/吊销策略），在 `AppContainer` 替换，并按后端域名配置 Digital Asset Links / 相关关联文件；这需要真实服务与网络，不在仓库内。
- 网关 `isAvailable()` 返回 true 仅表示调用入口已装配；真实可用性由后端配置、系统是否支持/有可用提供器以及调用时返回的异常决定。

### 4.3 本机生物识别

- `BiometricAuthProvider` 使用 `BiometricPrompt`，`isAvailable()` 与 `PromptInfo` 都只允许 `BIOMETRIC_STRONG`。**没有设备 PIN/图案/密码回退**，因此用户未录入强生物识别时不可用；取消、不可用、失败与成功区分处理，单次指纹不匹配由系统提示继续重试，取消会取消 pending continuation。
- 应用级生物识别与系统 Passkey 提示可能都由系统生物识别支撑，但职责不同：Passkey 私钥永远在 Credential Provider；应用 Keystore 密钥独立。

## 5. TOTP 绑定、校验、轮换与解绑

- 算法在纯 Kotlin 的 `core/domain/Totp.kt`：RFC 4226/6238 动态截断、常量时间比较、Base32 解码（拒绝非法字符与非零尾部位）；默认 SHA1 / 6 位 / 30 秒，可解析 `otpauth://totp/...` 的 `secret`、`issuer`、`account`、`algorithm`、`digits`、`period` 等参数；只接受 TOTP，拒绝 HOTP。校验窗口为 ±1 个周期（总共 3 个周期）。
- 绑定方式：本机生成随机密钥；或输入/导入 `otpauth://totp/...` 链接；或通过系统内容选择器选一张二维码图片，在内存中由 ZXing 解码。**没有相机扫描**，也没有相机或相册权限，所选图片不保留副本。二维码与 `otpauth` URI 在应用内由 ZXing 本地生成，不联网。
- 绑定流：`generateTotpSetup`/`importTotpUri` 把待确认配置放在 `OpenPayViewModel.pendingTotpConfig`，并把 issuer、account、`otpauth` URI 与手动密钥作为字符串放入 `TotpSetup` 供二维码和手动录入显示。此时万一是导入的 TOTP，只存在于内存。输入动态码且 `confirmTotpSetup` 通过后，才调用 `TotpRepository.save` 加密写入，并开启 TOTP 解锁标记。`confirmTotpSetup` 返回 `TotpConfirmResult.Confirmed / InvalidCode / NoPending / Failed`：动态码错误与加密保存失败分开提示；保存失败只包含异常类名链路（如 `VaultAccessException ← InvalidAlgorithmParameterException`），不含动态码、密钥或异常原文，界面把该提示做成可选择、可一键复制的非敏感文本。
- **手动密钥复制**：仅待确认绑定/轮换页面显示“一键复制手动密钥”按钮；点击后 `SecurityActions.copyTotpSetupKey()` 把当前待确认 `manualKey` 写入系统剪贴板，Android 13+ 标记 `EXTRA_IS_SENSITIVE`，并进入 30 秒倒计时。到点、再次复制、点取消、输入有效码完成确认、离开安全页（`DisposableEffect.onDispose`）或进入后台都会取消计时；如果剪贴板仍是本应用此会话写入的内容，就调用 `clearPrimaryClip()` 清除。只有 `pendingTotpConfig` 存在时才允许复制；确认绑定后该路径不再可复制，已绑定密钥只能经二次确认在当前页面内作为 TOTP 码计算使用。注意系统剪贴板本身由 Android 管理，Android 12 及以下其他应用可能在清除前读取；部分厂商系统可能提供剪贴板历史/跨设备同步，应用无法控制这类系统行为，若设备启用了此类功能应直接手动录入密钥而不点击复制。
- **临时密钥清除**：点取消、验证失败后重试期间不会保存；离开安全页、进入后台（`onAppBackgrounded`）、绑定成功、轮换/解绑或生成新待确认配置都会丢弃待确认配置与 UI 中的二维码/手动密钥引用，并用零填充待确认 `CharArray`。Java `String` 的内容不能保证被覆写，只能丢弃引用等待 GC；因此“清除”指不再由应用状态引用，而非物理内存擦除。剪贴板副本另受上一条的归属检查与系统边界约束。
- 校验与重放：同一 `TotpVerifier` 实例记录已接受的最大时间步，同一时间步只接受一次；用于解锁、敏感操作、轮换/解绑前确认。解绑或轮换后重置记录。应用进程重启后重放记录清空。
- 轮换：必须先验证当前动态码，再生成全新密钥并展示新二维码；新密钥通过动态码确认并原子替换旧密文前，旧密钥保持有效。解绑：先验证当前动态码，再删除 `totp.v1.enc` 与对应别名，并关闭 TOTP 解锁标记。
- 已确认的密钥会以 Base32 存在 AES-GCM 密文中，读取时解密为 `TotpConfig`，使用后在 `finally` 中把 secret `CharArray` 填零。`TotpSetup` 的二维码/手动密钥是内存中的字符串，不写到磁盘（除非用户确认绑定）。
- 与 Google Authenticator 的关系：这是标准 TOTP，兼容其“扫描二维码/输入设置密钥”功能；应用不会读取 Google 账号或 Authenticator 的私有数据，也没有 Google 登录 SDK。

## 6. 网络边界

默认设置：`offlineMode=true`、`binLookupEnabled=false`、`issuerArtEnabled=false`、`secureFlag=true`。`AppSettings.binNetworkAllowed = !offlineMode && binLookupEnabled`，`artNetworkAllowed` 同理。地址由 Gradle 属性写入 `BuildConfig`，默认空字符串，空即禁用；界面打开开关也不会在地址为空时发送请求。

| 动作 | 请求 | 响应 / 回退 |
|---|---|---|
| BIN 识别 | `POST` JSON `{"bin":"6–8位数字"}`，仅前缀 | 可选 `schemeId`/`kindId`/`issuerId`/`issuerName`，≤8 KB；错误/超时/坏 JSON 回退本地规则 |
| 在线发卡行卡面 | `GET {base}/{issuerId}`，只发送已识别的发行方 ID | 仅接受 `image/*`、PNG/JPEG/WebP 魔数、≤512 KB；缓存 7 天，失败回退旧缓存或 JSON 主题 |

- `WalletHttp`：连接/读/写 4 秒、整体 6 秒，不跟随重定向或 SSL 重定向，不重试；仅由调用点接受 HTTPS 且无 URL 用户名/密码的地址。不发送分析、崩溃或广告请求。Manifest 只声明 `INTERNET` 权限，禁止明文流量。
- BIN 请求在输入卡号时触发（`CardRecognitionUseCase`，只取规范化卡号的前 6–8 位）：先本地识别，仅在前缀至少 6 位、完全离线关闭且 BIN 开关开启时联网；服务端的 `schemeId`/`kindId` 只有在本地目录已存在才覆盖，`issuerId` 保留，发行方显示名优先本地目录。其余情况返回 `LOCAL_ONLY` / `LOCAL_FALLBACK` / `BIN_SERVICE`，网络失败不会保存任何数据。
- 发卡行卡面源只在打开开关、离线关闭且配置了 HTTPS 地址时拉取；发卡行 ID 只允许 `[A-Za-z0-9_-]{1,64}`。公开图片以明文缓存在 `cacheDir/issuer-art/art-<id>.bin`，可清除；缓存替换用 `Files.move`（支持时原子替换，否则 `REPLACE_EXISTING`），在 Windows 也能刷新过期缓存。
- 两个地址由构建者/部署者配置，不内置真实第三方接口或密钥；使用真实 BIN 数据源前需确认其授权与合规性。卡号完整 PAN、有效期、CVV、TOTP 密钥与持卡人信息都不在任何网络 DTO 中。

## 7. 截屏、后台遮罩与剪贴板

- `OpenPayApp` 计算 `secure = settings.secureFlag || state.locked || destination != Wallet`，通过 `ApplySecureFlag` 设置/清除窗口 `FLAG_SECURE`。因此首页可关闭防截屏；添加/编辑、卡详情、安全设置与锁定状态始终强制开启。即使首页关闭，`onPause` 也由原生 `PrivacyShieldView` 覆盖，`onResume` 才隐藏；遮罩是普通 View，不依赖下一帧 Compose，但系统截取最近任务缩略图的精确时序仍由 Android 决定，不能承诺所有厂商上完全无痕。
- `SensitiveClipboard.copy` 创建带随机 token 的 `ClipData`，Android 13+ 设置 `EXTRA_IS_SENSITIVE`；`clearIfOwned(token)` 只在当前主剪贴板仍是自己写入的 token 时调用 `clearPrimaryClip()`（旧版本写入空 clip）。应用不把被复制文本保存到数据库、文件或日志。
- `OpenPayViewModel` 统一管理一个“当前敏感剪贴板会话”（PAN 或待确认 TOTP 手动密钥），保存随机 token、拥有者与倒计时任务；开始新的复制前先取消旧任务并按旧 token 清理。两种复制成功后都启动 30 秒倒计时并更新各自的界面剩余秒数；到期清除并通知界面。再次复制、进入后台 `ON_STOP` 会取消倒计时并立即清理；离开详情页清理 PAN 会话，离开安全页、取消/确认绑定、轮换或解绑清理 TOTP 会话。若用户之后复制了别的内容，旧 token 不再匹配，不会清掉用户的新剪贴板内容；Android 12 及以下其他应用可能在剪贴板未清空前读取，或设备厂商提供剪贴板历史/同步，属于平台边界。

## 8. 已验证与未验证

- **已运行并通过（JVM）**：69 项单元测试——Luhn、前缀/优先级与部分卡号识别、JSON 配置校验、主题回退、3/4 位 CVV 配置策略（卡组织默认、BIN 规则覆盖、非法值拒绝）、TOTP 算法与重放、`otpauth` 解析、AES-GCM 往返/篡改/错误 AAD/密钥轮换、加密卡与 TOTP 仓库、网络请求内容/边界/失败回退、发卡行卡面 TTL 与缓存替换、临时 CVV 缓冲区清理，以及 3 项导航过渡方向测试。ViewModel 的保存失败分支、倒计时与真实系统剪贴板清理没有被 JVM 测试或真机验证；本次环境没有设备/模拟器，无法重演用户端的保存失败。
- **尚未验证（需要设备/模拟器或后端）**：真实 Android Keystore 密钥生成及硬件隔离、`BiometricPrompt` / `CredentialManager` 交互、Passkey 端到端注册与登录、Compose/Backdrop 实际渲染与低端机降级、`FLAG_SECURE`、真实系统剪贴板清理、照片选择器与二维码解码、R8 release 构建。
- **交付前必须决定**：接入经过审计的 Passkey 后端与 RP 关联、替换为有授权的 BIN 数据源与真实发卡行规则（当前 Gate 为虚构示例）、执行移动安全审计/依赖漏洞扫描、配置发布签名与发布构建。本仓库不包含这些生产资产。
