# 项目架构与扩展点

OpenPay 采用多模块、单向依赖的 Android 架构，包前缀 `app.openpay.wallet`。核心业务与主题规则不依赖 Compose、Room、网络或 Keystore 具体实现；`AppContainer` 是唯一依赖装配点（手动 DI，而非 Hilt）。选择手动构造是因为模块少、对象生命周期清楚，测试直接传假实现即可，也减少注解处理与生成代码。

## 1. 目录结构（实际文件）

```text
openpay/
├── app/                                  # 应用壳、组合根、导航状态、ViewModel、锁屏
│   ├── build.gradle.kts
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── res/xml/{network_security_config,data_extraction_rules}.xml
│       └── java/app/openpay/wallet/
│           ├── OpenPayApplication.kt
│           ├── MainActivity.kt           # ComposeView + 原生后台隐私遮罩
│           ├── AppContainer.kt           # 唯一装配点
│           ├── OpenPayViewModel.kt         # 应用状态与安全操作编排（不含 CVV）
│           ├── OpenPayApp.kt               # 页面导航、Haze 宿主、FLAG_SECURE、锁屏覆盖层
│           ├── LockScreen.kt
│           └── PrivacyShieldView.kt
├── core/
│   ├── model/                            # 纯 Kotlin：DTO、存储模型、认证/设置模型
│   │   ├── build.gradle.kts
│   │   └── src/main/
│   │       ├── java/.../model/{CardRecord,CardCatalog,CardTheme,SecurityModels}.kt
│   │       └── resources/config/{card_catalog,card_themes}.json   # 同时打包为 APK assets
│   ├── domain/                           # 纯 Kotlin/JVM：规则、接口、用例、TOTP
│   │   ├── build.gradle.kts
│   │   ├── src/main/java/.../domain/
│   │   │   ├── {LuhnValidator,ExpiryValidator,CardNumberFormatter,CardValidator}.kt
│   │   │   ├── {CardIdentifier,CardThemeResolver,ConfigValidation,Totp}.kt
│   │   │   ├── auth/AuthContracts.kt
│   │   │   ├── repositories/Repositories.kt
│   │   │   └── usecase/{CardRecognition,IssuerArtSource}.kt
│   │   └── src/test/...                 # JSON 样例、识别、主题、校验收敛、TOTP 等测试
│   ├── security/                         # Android 安全实现
│   │   └── src/main/java/.../security/
│   │       ├── SensitiveClipboard.kt
│   │       ├── crypto/{SecretKeyProvider,KeystoreKeyProvider,AesGcmCipher}.kt
│   │       └── auth/{CredentialManagerPasskeyGateway,PasskeyAuthProvider,BiometricAuthProvider,UnconfiguredPasskeyBackend}.kt
│   └── data/                             # Room、DataStore、加密仓库、可选网络与缓存
│       └── src/main/java/.../data/
│           ├── {DataJson,DataFactories}.kt
│           ├── assets/ConfigAssetSource.kt
│           ├── db/WalletDatabase.kt
│           ├── repository/{EncryptedCardRepository,EncryptedTotpRepository,SettingsRepositoryImpl}.kt
│           ├── network/{HttpBinLookupSource,HttpIssuerArtSource,HttpSupport}.kt
│           └── face/DefaultIssuerArtRepository.kt
├── ui/designsystem/                      # 视觉与安全输入基础组件
│   ├── build.gradle.kts
│   ├── src/main/java/.../designsystem/
│   │   ├── theme/OpenPayTheme.kt
│   │   ├── glass/{GlassSurface,LiquidBackground,GlassComponents}.kt
│   │   ├── secure/{EphemeralCvvBuffer,MaskedCvvField,QrCode}.kt
│   │   └── card/CardFace.kt
│   └── src/test/.../EphemeralCvvBufferTest.kt
├── feature/
│   ├── wallet/                           # 卡包主页、添加/编辑与裁剪、详情与二次确认
│   │   └── src/main/java/.../feature/wallet/{WalletScreen,AddEditScreen,CardImageCropper,CardDetailScreen}.kt
│   └── security/                         # 安全页与契约接口
│       └── src/main/java/.../feature/security/{SecurityScreen,SecurityContracts}.kt
├── docs/{ARCHITECTURE,SECURITY,UI_DIRECTION}.md
├── gradle/libs.versions.toml             # 统一版本目录
├── gradle/wrapper/ + gradlew(.bat)       # Gradle 8.14.3 wrapper
├── build.gradle.kts / settings.gradle.kts / gradle.properties
└── README.md                              # 构建、配置、验证结果与能力边界
```

用户自定义卡面文件名是随机 ID（`faceId`），不是用户原文件名；卡面图片字节由 `EncryptedCardRepository.saveCustomFace/loadCustomFace` 管理。裁剪发生在 feature 层的 `CardImageCropper`，字节随后交给仓库加密。

## 2. 依赖方向

```text
:app
 ├─► :feature:wallet ──► :ui:designsystem ──► :core:model
 │        └──────────► :core:domain ──► :core:model
 ├─► :feature:security ─► :ui:designsystem, :core:domain, :core:model
 ├─► :ui:designsystem ──► :core:model + Haze
 ├─► :core:data ──► :core:domain, :core:model, :core:security
 ├─► :core:security ──► :core:domain, :core:model
 └─► :core:model, :core:domain
```

- `core:model`、`core:domain` 是纯 Kotlin/JVM，不依赖 Android；可以只跑 JUnit。
- `ui:designsystem` 的玻璃组件、CVV 控件与卡面渲染只接收数据/回调，不访问 Keystore、Room、DataStore 或网络；但 CVV 控件需要 Android 的 `Lifecycle` 观察者，所以整个模块仍是 Android Library。
- `feature:*` 只拿状态和动作接口；`feature:security` 的 `SecurityActions` 由 `OpenPayViewModel` 实现，页面不直接触碰 Credential Manager、Keystore 或 DataStore。
- `app` 直接依赖 Room、Kotlinx Serialization、OkHttp、Haze 是因为这些类型出现在 `AppContainer` / `OpenPayApp` 的公开构造签名里；业务实现仍留在对应库模块。
- 资源只有一份真相：`core:model/src/main/resources/config/*.json` 作为 `app` 的 assets source；`ConfigAssetSource` 加载并校验它们。

## 3. 关键数据流

### 3.1 卡识别与可选 BIN

```text
表单输入原始卡号（仅内存）
  → CardNumberFormatter.digitsOnly
  → CardIdentifier：Luhn、长度、本地 binRules
       priority 高者先；同优先级匹配前缀更长者先；同长按 id 字典序
       fullyValid = 已识别 scheme && 长度合法 && Luhn 通过
  → CardRecognitionUseCase.recognize(raw)
       若 已离线 || 长度<6 || BIN 开关关：LOCAL_ONLY，零请求
       否则：仅以前 6–8 位调用可选 BinLookupSource（此时 networkAttempted=true）
       成功：BIN_SERVICE；远程 scheme/kind 仅当地表白名单认识才覆盖，issuer 名称优先本地目录
       失败/超时/坏响应：LOCAL_FALLBACK，保留本地结果
```

BIN 远程查询不写入任何数据；本地规则允许输入过程中识别部分前缀（`schemeRecognized` 可以早于 `fullyValid`），完全合法才允许保存。

### 3.1.1 保存链路与失败诊断

`AddEditScreen` 先做本地校验并展示所有字段错误，再由 `OpenPayViewModel.saveCard(draft, newFaceBytes)` 返回 `CardSaveResult.Saved / Invalid / Failed`；`Invalid` 列出具体校验原因，`Failed` 带保存阶段（自定义卡面或卡片信息）和异常类名链路。日志与界面只使用异常类名，不读取或记录异常消息、卡号、备注或任何验证值。自定义卡面先加密写入，再保存卡片密文；卡片记录写入成功前失败会清理本次新卡面，写入成功后清理旧卡面的失败不影响成功结果。CVV 控件不参与该链路，也不向表单、ViewModel 或仓库提交任何值。

### 3.2 卡面主题解析

`CardThemeResolver.resolve(customFaceId, hasReadableCustomFace, issuerId, schemeId)` 按注册表规则取最高 `priority`（同优先级按 id 字典序），依次尝试：

1. 用户自定义图片：不占 JSON 主题条目；`customFaceId` 存在且卡面文件可读时优先（图片由用户选择后裁剪并加密保存）。
2. `target.type=issuer`：按 `issuerId` 匹配，如 `gate` → “Gate 虚拟卡 · 晨雾蓝”。
3. `target.type=scheme`：按 `schemeId` 匹配 Visa / Mastercard / 银联。
4. `target.type=fallback`：所有缺省情况；注册表必须至少有一个 fallback，否则加载校验报错。

在线拉取的公开发卡行图片不是新的主题层：`OpenPayViewModel.refreshIssuerArt` 只为已识别的 `issuerId` 取图，界面在存在该图时叠加为发卡行卡面素材；取图失败/无图仍显示 JSON 主题。自定义卡面存在但不可读时继续向下回退，不显示破图。

### 3.3 JSON 配置

- `config/card_catalog.json` 的 `kinds`、`schemes`、`issuers`、`binRules` 通过 `ConfigValidation.validateCatalog` 校验 schema、唯一 ID、外键、长度、BIN 区间合法性与 `cvvLength`（只允许 3 或 4）。`schemes[].cvvLength` 默认 3，可选用 `binRules[].cvvLength` 对某个 BIN 区间覆盖；识别结果带出生效位数，`MaskedCvvField` 按它分配 3 或 4 个掩码槽位。新增发卡行只需加 `issuers` 与对应 `binRules`；新增卡组织加 `schemes`、规则和主题。
- `config/card_themes.json` 的 `themes` 通过 `validateThemes(catalog)` 校验唯一 ID、合法 target、颜色十六进制格式和必备颜色数量。新增主题只改 JSON；Composable 不认识任何发卡行或卡组织名称。
- 示例（均来自实际 JSON，保留有效值）：

```json
// card_catalog.json 片段：卡组织默认的 CVV 位数
{
  "id": "amex",
  "displayName": "American Express",
  "badgeText": "AMEX",
  "lengths": [15],
  "luhnRequired": true,
  "cvvLength": 4
}

// card_catalog.json 片段：Gate 规则是虚构示例，sample=true；未写 cvvLength 时继承卡组织默认值
{
  "id": "sample-gate-virtual",
  "priority": 100,
  "schemeId": "visa",
  "kindId": "virtual",
  "issuerId": "gate",
  "lengths": [16],
  "prefixRanges": [{ "from": "489900", "to": "489999" }],
  "sample": true
}

// card_themes.json 片段：发卡行专属卡面
{
  "id": "gate-virtual",
  "name": "Gate 虚拟卡 · 晨雾蓝",
  "target": { "type": "issuer", "id": "gate" },
  "priority": 20,
  "style": {
    "gradient": ["#16324F", "#356C9B", "#B9D9F0"],
    "glow": "#DFF3FF",
    "ink": "light",
    "badge": "GATE",
    "subtitle": "VIRTUAL"
  }
}
```

- 卡种/主题/发卡行注册表都在 JSON 中，识别算法（`CardIdentifier`）和主题解析器（`CardThemeResolver`）只解释配置。业务变化优先改配置；只有新增规则种类或新网络来源时才改领域/数据模块，并在 `AppContainer` 装配。

## 4. 数据与安全职责

| 层 | 负责 | 不负责 |
|---|---|---|
| `data` | JSON/asset 加载、Room、加密仓库、DataStore、网络与缓存、离线回退 | 卡号规则优先级、主题样式选择、UI |
| `domain` | Luhn、前缀/主题解析、配置校验、TOTP 算法与重放、接口/用例 | Android 窗口、Keystore、网络客户端 |
| `security` | AES-GCM 信封、Android Keystore 密钥、BiometricPrompt、Credential Manager 网关、剪贴板 | 业务表单、卡面、导航 |
| `ui` | 玻璃组件、自绘键盘、掩码、Canvas 解码、二维码渲染、状态展示 | 持久化、网络拼装、保存 CVV |
| `app` | 组合根、页面导航、状态编排、隐私遮罩与窗口标志 | 业务算法细节、系统认证实现 |

安全细节（CVV 清理、各 Keystore 别名、Passkey 后端前提、TOTP 生命周期、网络限制、验证结果）见 [SECURITY.md](SECURITY.md)。

## 5. 玻璃材质与降级

- `GlassSurface` 用 Haze 的 `hazeEffect(state, HazeStyle(...))`：冷色半透明底、轻度 tint、`blurRadius = 26.dp`、少量 noise，再叠一条线性渐变高光细边。`LiquidBackground` 是 `hazeSource` 的冷雾渐变 + 三条缓慢移动的柔光，周期 20–31 秒。
- `rememberGlassTier()`：API 31+ 且非 `ActivityManager.isLowRamDevice` 使用 `FULL`（真实 Haze 模糊）；API < 31 或低内存设备使用 `LITE`（`GlassFallback` 不透明磨砂底色，保留所有布局、交互与安全控件）。预览或未提供 `HazeState` 时也自动走实色回退。
- Haze 只承担材质；不引入 `Backdrop` 之类额外库。选择 Haze 1.6.10 的原因是它在当前 Kotlin/Compose 版本下编译通过、直接从 Compose 背景采样，便于按设备能力做低端回退，也不需要额外权限。真机渲染尚未验证。
