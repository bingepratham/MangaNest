$ErrorActionPreference = 'Stop'
$path = Join-Path $PSScriptRoot 'app\src\main\java\com\example\manhwanest\update\AppUpdater.kt'
$code = [IO.File]::ReadAllText($path)

$pattern = '(?s)/\*\* Offers a waiting update.*?(?=private fun onOpen\()'
if (-not [regex]::IsMatch($code, $pattern)) {
    throw 'watch() was not found. Nothing was changed.'
}

$block = @'
/** Offers a waiting update once per fresh open, not on return from the background. */
    @JvmStatic
    fun watch(app: Application) {
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            // True for a new process; a fresh splash sets it again if the process stayed alive.
            private var due = true

            override fun onActivityCreated(activity: Activity, state: Bundle?) {
                if (state == null && activity.javaClass.simpleName == "SplashActivity") due = true
            }

            override fun onActivityResumed(activity: Activity) {
                if (!due || activity.javaClass.simpleName in quietScreens) return
                due = false
                onOpen(activity)
            }

            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    
'@

$code = [regex]::Replace($code, $pattern, { param($m) $block })
[IO.File]::WriteAllText($path, $code, (New-Object Text.UTF8Encoding($false)))
Write-Host 'Update pop-up now shows only on a fresh open.'
