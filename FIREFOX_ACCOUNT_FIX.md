# Firefox Account cold-start recovery fix

## Changes

- Use Mozilla Android Components' own `FxaAccountManager` / `AccountStorage` as the single source of truth for account credentials. Removed the previous custom JSON snapshot code because it referenced state preference constants that were not defined in this project and depended on undocumented internal JSON fields.
- Enable `DeviceConfig.secureStateAtRest` so Mozilla's account storage encrypts persisted FxA state with Android Keystore on supported Android versions. Android Components documents automatic migration from the previous plaintext account storage.
- Retry manager creation/start after a previously signed-in account is unexpectedly reported missing during cold start. Closing/recreating the manager does not call logout or clear AccountStorage.
- Do not treat arbitrary HTTP 401 responses from the Viaduct HTTP backend as proof that the Firefox refresh token is invalid.
- Protect `FxaApi.start()` with a coroutine Mutex and set `started` only after manager construction succeeds.
- Do not clear Mafari's `signed_in` marker from `onReady(false)`. SDK restore failures can reach NotAuthenticated without being a user-requested logout. The marker is cleared only by the account logout callback.
- If initialization throws, keep the UI in Loading, retain the previous signed-in marker, and allow a later initialization attempt instead of forcing SignedOut.

## Validation status

Static source checks completed. A Gradle compile could not be run in this environment because the Gradle wrapper distribution (`gradle-9.9.3`) was not cached and network access to `services.gradle.org` was unavailable. Please run `./gradlew :app:compileGeckoDebugKotlin` (or the sync-enabled variant used by your project) in the normal build environment.

## Important

This change preserves existing Mozilla-managed account state and does not copy, export, or manually store refresh/session tokens. It cannot restore credentials that were already deleted by an earlier build, an uninstall/data-clear, or an SDK state reset.

## 启动恢复失败导致凭证被删（FxaStateGuard）

依据 application-services 上游 main 分支源码（未核对构建实际解析到的版本）：
`Initialize` 时 `ensure_capabilities` 的任何错误（含网络错误，上游 TODO bug 2070265）都会转入 AuthIssues，
`on_auth_issues()` 随即删除 refresh token 并落盘。原有重试遇到 needsReauth 直接放弃。

现在启动前留底已加密的状态密文，启动掉进 AuthIssues 时放回并重建管理器重试。
依赖 `fxaStateAC_kp_post_m` / `fxaState` 这两个 SDK 内部名称，升级组件时需核对。

状态：未编译、未真机验证。
