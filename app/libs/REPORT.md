# Shizuku Java API libraries (13.1.5) — provisioning report

All files are in `/tmp/opencode/lpe2/app/libs/`.
Classpath order used for javac/dex:

```
/root/android-sdk/platforms/android-36/android.jar:shizuku-api.jar:shizuku-provider.jar:shizuku-aidl.jar:shizuku-shared.jar:shizuku-compat.jar
```

(the order of the shizuku jars does not matter; `libs/*.jar` is fine — `/tmp/opencode/lpe2/app/alt-13.1.0/` is a subdirectory of `app/`, NOT of `libs/`)

## Jar list (sizes + sha256)

| File | Size (bytes) | SHA-256 | Origin |
|---|---|---|---|
| `shizuku-api.jar` | 25678 | `4315fcd853f487321548be5a997749fe43105fa29aaaa6f6e7a8cdc958a38357` | `classes.jar` from `dev.rikka.shizuku:api:13.1.5` AAR |
| `shizuku-provider.jar` | 6671 | `35aee86b938cb8d06b315c9d73c30f41ec7cfdc10009a5de83733bc5c4db5051` | `classes.jar` from `dev.rikka.shizuku:provider:13.1.5` AAR |
| `shizuku-aidl.jar` | 25083 | `584945c98f21b0c4e3ccdb74b51528f89852174c30bb2a4786c43a8ca456e496` | `classes.jar` from `dev.rikka.shizuku:aidl:13.1.5` AAR (transitive, compile) |
| `shizuku-shared.jar` | 2130 | `8557b8c715d374f8da18e148ca5b971d1c7435e91447e6d4f7664403c7328760` | `classes.jar` from `dev.rikka.shizuku:shared:13.1.5` AAR (transitive, compile) |
| `shizuku-compat.jar` | 1146 | `4dc56d8883b231aa14091de72004b9bad5ba8399469bf8c4ca39da3cd4d3032f` | **local shim** built here, `rikka.shizuku.ShizukuProcessCompat` (see below) |

## Transitive dependencies (from the POMs)

`api-13.1.5.pom` `<dependencies>`:
- `dev.rikka.shizuku:aidl:13.1.5` (compile) → **`shizuku-aidl.jar`** — contains `moe.shizuku.server.IShizukuService`, `IShizukuApplication`, `IShizukuServiceConnection`, `IRemoteProcess` (+ `$Stub`/`$Stub$Proxy`/`$Default`). `rikka.shizuku.Shizuku` references these types directly in its fields/methods, so javac and d8 need them. (d8 fails with missing-class errors otherwise; javac fails on `Shizuku.class` field types if absent.)
- `dev.rikka.shizuku:shared:13.1.5` (compile) → **`shizuku-shared.jar`** — contains `rikka.shizuku.ShizukuApiConstants` (bundle keys, `BINDER_DESCRIPTOR`, `SERVER_VERSION=13`, `SERVER_PATCH_VERSION=5`) and `rikka.shizuku.shared.BuildConfig`. Referenced by `Shizuku`/`ShizukuProvider`.
- `androidx.annotation:annotation:1.3.0` (runtime) → **NOT downloaded, NOT needed.** Its annotations are `CLASS`/`RUNTIME`-retention only and are not referenced in any method signature used by the app; javac 17 tolerates the unresolved annotation attributes and d8 36.0.0 emitted zero missing-class warnings without it. Keep it out of the classpath unless something else needs it.

`shared-13.1.5.pom`: `aidl` (runtime), `androidx.annotation` (runtime). `aidl-13.1.5.pom`: no dependencies.
`provider-13.1.5.pom`: `api` (runtime), `androidx.annotation` (runtime).

Other third-party libs (`dev.rikka.tools.refine`, Kotlin, AndroidX) are **not** referenced by these 13.1.5 jars; nothing else was needed.

`shizuku-provider.jar` additionally contains `moe.shizuku.api.BinderContainer` (parcelable used in `getBinder`/`sendBinder` bundles) and `rikka.shizuku.ShizukuProvider` (+ `$1`).
`shizuku-api.jar` also contains `rikka.sui.Sui`, `rikka.shizuku.ShizukuRemoteProcess`, `ShizukuBinderWrapper`, `ShizukuServiceConnection(s)`, `SystemServiceHelper`, `ShizukuSystemProperties`.

## !! CRITICAL: newProcess is PRIVATE in 13.1.5 !!

`javap` on `shizuku-api.jar` (13.1.5):

```
  private static rikka.shizuku.ShizukuRemoteProcess newProcess(java.lang.String[], java.lang.String[], java.lang.String);
```

So the original smoke line

```java
java.lang.Process p = Shizuku.newProcess(new String[]{"sh","-c","id"}, new String[]{"PATH=/system/bin"}, "/data/local/tmp");
```

fails to compile:

```
error: newProcess(String[],String[],String) has private access in Shizuku
```

History (checked on Maven Central): `newProcess` was **public** (and `@Deprecated`) in 12.1.0, 12.2.0, 13.0.0 and **13.1.0**; it was made **private** starting with **13.1.1** (13.1.1 … 13.1.5 all private). In 13.1.5 the only implementation is:

```java
private static ShizukuRemoteProcess newProcess(String[] cmd, String[] env, String dir) {
    try { return new ShizukuRemoteProcess(requireService().newProcess(cmd, env, dir)); }
    catch (RemoteException e) { throw rethrowAsRuntimeException(e); }
}
```

It is the only deprecated method in `Shizuku` 13.1.5 (verified via `javap -v`: `Deprecated: true` only on `newProcess`). Upstream javadoc says *"This method should only be used when you are transitioning from 'su'… planned to be removed from Shizuku API 14"*.

### Two working options

**Option A (recommended, keeps 13.1.5): use `shizuku-compat.jar`**

`rikka.shizuku.ShizukuProcessCompat` (same-package class, so it can call protected `Shizuku.requireService()` and the package-private `ShizukuRemoteProcess(IRemoteProcess)` ctor):

```java
package rikka.shizuku;
import android.os.RemoteException;
public final class ShizukuProcessCompat {
    private ShizukuProcessCompat() {}
    public static Process newProcess(String[] cmd, String[] env, String dir) {
        try {
            return new ShizukuRemoteProcess(Shizuku.requireService().newProcess(cmd, env, dir));
        } catch (RemoteException e) {
            throw new RuntimeException(e);
        }
    }
}
```

Change the app source line from `Shizuku.newProcess(...)` to `rikka.shizuku.ShizukuProcessCompat.newProcess(...)` (returns `android.os.Process`-compatible `java.lang.Process`; actual object is `rikka.shizuku.ShizukuRemoteProcess`, `waitFor()` works the same). `shizuku-compat.jar` is already in `libs/` and included in the verified dex.

**Option B (zero source change): use API 13.1.0**

`/tmp/opencode/lpe2/app/alt-13.1.0/` holds `shizuku-{api,provider,aidl,shared}.jar` from **13.1.0** where `newProcess` is public. Verified: the *unmodified* smoke line compiles and dexes cleanly against these 4 jars. **Do not mix** these with the 13.1.5 jars in one classpath/dex (duplicate classes). If you switch, use `alt-13.1.0/*.jar` instead of `libs/shizuku-*.jar` (and you can drop `shizuku-compat.jar`).

## Confirmed javap signatures (13.1.5, verbatim)

From `javap -p -classpath shizuku-api.jar rikka.shizuku.Shizuku`:

```
  public static boolean pingBinder();
  public static int checkSelfPermission();
  public static void requestPermission(int);
  public static boolean shouldShowRequestPermissionRationale();
  public static void addRequestPermissionResultListener(rikka.shizuku.Shizuku$OnRequestPermissionResultListener);
  public static void addRequestPermissionResultListener(rikka.shizuku.Shizuku$OnRequestPermissionResultListener, android.os.Handler);
  public static boolean removeRequestPermissionResultListener(rikka.shizuku.Shizuku$OnRequestPermissionResultListener);
  private static rikka.shizuku.ShizukuRemoteProcess newProcess(java.lang.String[], java.lang.String[], java.lang.String);
  public static int getUid();
  public static int getVersion();
  public static android.os.IBinder getBinder();
```

Related (may be useful): `public static int getServerPatchVersion();`, `public static boolean isPreV11();`, `public static void addBinderReceivedListener(rikka.shizuku.Shizuku$OnBinderReceivedListener);`, `public static void addBinderReceivedListenerSticky(rikka.shizuku.Shizuku$OnBinderReceivedListener);`, `public static void addBinderDeadListener(rikka.shizuku.Shizuku$OnBinderDeadListener);`, `public static int checkRemotePermission(java.lang.String);`, `public static void exit();`.

Listener interface (`javap -classpath shizuku-api.jar 'rikka.shizuku.Shizuku$OnRequestPermissionResultListener'`):

```
public interface rikka.shizuku.Shizuku$OnRequestPermissionResultListener {
  public abstract void onRequestPermissionResult(int, int);
}
```

Method name is **`onRequestPermissionResult(int requestCode, int grantResult)`** (2 ints, returns void; `grantResult == android.content.pm.PackageManager.PERMISSION_GRANTED` i.e. 0 means granted). In Java source it is `Shizuku.OnRequestPermissionResultListener` (nested interface). Not annotated with `@FunctionalInterface` in bytecode? It is a plain single-method interface, so lambdas work.

`ShizukuRemoteProcess` (`javap`):
```
public class rikka.shizuku.ShizukuRemoteProcess extends java.lang.Process implements android.os.Parcelable {
  public java.io.OutputStream getOutputStream();
  public java.io.InputStream getInputStream();
  public java.io.InputStream getErrorStream();
  public int waitFor() throws java.lang.InterruptedException;
  public int exitValue();
  public void destroy();
  public boolean alive();
  public boolean waitForTimeout(long, java.util.concurrent.TimeUnit) throws java.lang.InterruptedException;
  public android.os.IBinder asBinder();
}
```
(its `IRemoteProcess` ctor is package-private — only reachable via `shizuku-compat.jar` or from `rikka.shizuku`.)

Provider (`javap -classpath shizuku-provider.jar rikka.shizuku.ShizukuProvider`):
```
public class rikka.shizuku.ShizukuProvider extends android.content.ContentProvider {
  public static final java.lang.String METHOD_SEND_BINDER;
  public static final java.lang.String METHOD_GET_BINDER;
  public static final java.lang.String ACTION_BINDER_RECEIVED;
  public static final java.lang.String PERMISSION;             // "moe.shizuku.manager.permission.API_V23"
  public static final java.lang.String MANAGER_APPLICATION_ID; // "moe.shizuku.privileged.api"
  public static void setIsProviderProcess(boolean);
  public static void enableMultiProcessSupport(boolean);
  public static void disableAutomaticSuiInitialization();
  public static void requestBinderForNonProviderProcess(android.content.Context);
  public void attachInfo(android.content.Context, android.content.pm.ProviderInfo);
  public boolean onCreate();
  public android.os.Bundle call(java.lang.String, java.lang.String, android.os.Bundle);
  public final android.database.Cursor query(...);
  public final java.lang.String getType(android.net.Uri);
  public final int delete(...); public final int update(...);  // (insert/getType/query/delete/update overridden final, mostly no-ops)
}
```

`rikka.shizuku.shared.BuildConfig` also exists in shared jar; `rikka.shizuku.ShizukuApiConstants` has `SERVER_VERSION=13`, `SERVER_PATCH_VERSION=5`, `BINDER_DESCRIPTOR="moe.shizuku.server.IShizukuService"`.

## Smoke test commands and results

Original smoke (as given in the task) against 13.1.5:

```
$ javac -source 8 -target 8 -nowarn \
    -classpath "/root/android-sdk/platforms/android-36/android.jar:/tmp/opencode/lpe2/app/libs/*" \
    -d out smoke/Smoke.java
error: newProcess(String[],String[],String) has private access in Shizuku
```
→ only that one error; all other calls resolved. (Note: the app's real listener calls were also verified in the fixed smoke below.)

Fixed smoke (`Smoke.java` using `shizuku-compat.jar`, plus add/remove of `OnRequestPermissionResultListener`):

```java
package smoke;
import rikka.shizuku.Shizuku;
import rikka.shizuku.ShizukuProcessCompat;
class Smoke {
    static void t() throws Exception {
        Shizuku.pingBinder();
        int r = Shizuku.checkSelfPermission();
        Shizuku.requestPermission(1);
        Shizuku.shouldShowRequestPermissionRationale();
        Shizuku.OnRequestPermissionResultListener l = new Shizuku.OnRequestPermissionResultListener() {
            @Override public void onRequestPermissionResult(int requestCode, int grantResult) {}
        };
        Shizuku.addRequestPermissionResultListener(l);
        Shizuku.removeRequestPermissionResultListener(l);
        java.lang.Process p = ShizukuProcessCompat.newProcess(new String[]{"sh","-c","id"}, new String[]{"PATH=/system/bin"}, "/data/local/tmp");
        p.waitFor();
        Shizuku.getUid();
        Shizuku.getVersion();
    }
}
```

Compile (13.1.5 set) — **OK**:

```
mkdir -p out
/usr/lib/jvm/java-17-openjdk-arm64/bin/javac -source 8 -target 8 -nowarn \
  -classpath "/root/android-sdk/platforms/android-36/android.jar:/tmp/opencode/lpe2/app/libs/*" \
  -d out smoke/Smoke.java
# -> exit 0, produced out/smoke/Smoke.class + Smoke$1.class
```

Dex (13.1.5 set) — **OK, zero warnings**:

```
mkdir -p dexout
/root/android-sdk/build-tools/36.0.0/d8 \
  --lib /root/android-sdk/platforms/android-36/android.jar \
  --min-api 30 --output dexout \
  $(find out -name '*.class') \
  /tmp/opencode/lpe2/app/libs/shizuku-api.jar \
  /tmp/opencode/lpe2/app/libs/shizuku-provider.jar \
  /tmp/opencode/lpe2/app/libs/shizuku-aidl.jar \
  /tmp/opencode/lpe2/app/libs/shizuku-shared.jar \
  /tmp/opencode/lpe2/app/libs/shizuku-compat.jar
# -> exit 0, dexout/classes.dex 60496 bytes
```

(If libs are passed as jars and the class files are not needed, d8 can take just the jars; `Smoke.class` only proves app-call linkage.)

Fallback 13.1.0 check — original unmodified smoke (with `Shizuku.newProcess`), classpath = `alt-13.1.0/*.jar`:
- javac: **OK** (only deprecation note)
- d8: **exit 0**, `classes.dex` 59296 bytes

## Manifest requirements found by inspecting the provider jar

From `ShizukuProvider.attachInfo()` bytecode (runs on app start; **throws `IllegalStateException` = immediate crash** if violated):
- `android:multiprocess` must be `false` → error message `android:multiprocess must be false`
- `android:exported` must be `true` → error message `android:exported must be true`

Authority:
- Must be `<application package>.shizuku` (e.g. `org.rootme.iqooz10.shizuku`), because `ShizukuProvider.requestBinderForNonProviderProcess()` hard-codes `content://<context.getPackageName()>.shizuku` and calls method `"getBinder"`; the Shizuku manager side uses the same `${applicationId}.shizuku` convention. (`ShizukuProvider` itself does not parse/validate the authority in `call()`.)
- The existing `/tmp/opencode/lpe2/app/AndroidManifest.xml` already matches all of the above (`authorities="org.rootme.iqooz10.shizuku"`, `multiprocess="false"`, `exported="true"`, `enabled="true"`, `permission="android.permission.INTERACT_ACROSS_USERS_FULL"`) and matches upstream README (the `INTERACT_ACROSS_USERS_FULL` permission is required on the `<provider>` to stop normal apps from calling `sendBinder`/`getBinder`; the app itself does not request it).

Other things the provider AAR manifest would have merged (plain aapt2 does NOT merge AAR manifests, so add manually if wanted):
- `<uses-permission android:name="moe.shizuku.manager.permission.API_V23" />` — already present in the app manifest (also exposed as `ShizukuProvider.PERMISSION`). Needed so the Shizuku app can grant API access / attach to the app (API 23+ protocol).
- `<application><meta-data android:name="moe.shizuku.client.V3_SUPPORT" android:value="true" /></application>` — **currently MISSING** from the app manifest. It comes from `provider.aar`'s AndroidManifest and tells the Shizuku manager that the client speaks the v13 protocol. Not referenced by any class in the shizuku jars (so no crash without it), but with Gradle this would have been merged automatically; recommended to add it under `<application>` for v13 compatibility with the Shizuku app.
- AAR manifests declare `minSdkVersion 23` (provider) / `24` (api); app uses 30 — fine. `R.txt` is empty for all four AARs → no resources to merge.

## Things that can break a plain-aapt2 build

1. **`Shizuku.newProcess` won't compile against 13.1.5** (private). Use `shizuku-compat.jar` + `ShizukuProcessCompat.newProcess`, or switch to `alt-13.1.0/` jars. (Biggest issue.)
2. **Missing transitive jars**: you MUST dex `shizuku-aidl.jar` and `shizuku-shared.jar` alongside `shizuku-api.jar`/`shizuku-provider.jar`. `Shizuku.class` and `ShizukuProvider.class` reference `moe.shizuku.server.*` and `rikka.shizuku.ShizukuApiConstants`; leaving them out gives d8 missing-class errors (and a NoClassDefFoundError at runtime).
3. **Classpath globbing**: keep `alt-13.1.0/` out of the classpath when using 13.1.5 (it's a sibling of `libs/`, not inside, so `libs/*.jar` is safe). Never mix both sets (duplicate classes → d8 error).
4. **Provider class must be in the dex**: `rikka.shizuku.ShizukuProvider` (in `shizuku-provider.jar`) is instantiated by the framework from the manifest before any app code runs. If the provider jar isn't dexed, the app crashes at startup with `ClassNotFoundException`. Also keep the class name un-obfuscated (no shrinking/obfuscation here).
5. **Manifest attributes that crash `attachInfo`**: `android:multiprocess="true"` or `android:exported="false"` on the provider → `IllegalStateException` on process start.
6. **Missing `moe.shizuku.client.V3_SUPPORT` meta-data** (normally merged from provider AAR) — add under `<application>` for v13 protocol advertisement.
7. `queries` entry for `moe.shizuku.privileged.api` (already in manifest) is needed on API 30+ for package visibility / detecting the Shizuku app; `uses-permission moe.shizuku.manager.permission.API_V23` required (already present).
8. `ShizukuProvider.onCreate()` calls `rikka.sui.Sui.init(packageName)` unless `disableAutomaticSuiInitialization()` was called; `Sui` is inside `shizuku-api.jar` (no extra jar), and it reads the raw `content://moe.shizuku.privileged.api.sui...` provider URI — safe if absent (returns false). No Sui dependency needed.
9. `Shizuku.addRequestPermissionResultListener` requires `android.os.Handler`/main looper at call time (main thread), not a build issue; listener callbacks are dispatched on the main handler.

## Cleanup done

`smoke/`, `out/`, `dexout/`, temporary `.aar`/`.pom`/extraction dirs were removed. `libs/` contains only the 5 jars above + this `REPORT.md`. Staged fallback `alt-13.1.0/` (4 jars, ~57 KB) lives in `/tmp/opencode/lpe2/app/alt-13.1.0/`.
