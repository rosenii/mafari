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

## 清理后台后“登录已失效”：缺少 session token

真机诊断日志：冷启动不发任何请求即判为需重新认证。上游 `stored_auth_state()` 在没有 session token 时返回 Invalid，
而 `applicationScopes` 为空，登录时没有申请 `SCOPE_SESSION`。现已补上。
已保存的旧登录没有 session token，需要重新登录一次。此前的 FxaStateGuard 基于错误推测，已撤销。
状态：待编译与真机验证。
