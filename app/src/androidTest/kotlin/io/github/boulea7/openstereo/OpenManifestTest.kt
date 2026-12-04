package io.github.boulea7.openstereo

import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.pm.PermissionInfo
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Manifest 契约守卫（WP4，SPEC §9.2）：零权限 / 无 INTERNET、
 * PICO 实验 API 与 R1001 图标 meta、MainPlanarWindow 1040x740、
 * VIEW/SEND content 过滤器、Activity configChanges 与 singleTask。
 */
@RunWith(AndroidJUnit4::class)
class OpenManifestTest {

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val packageName = "io.github.boulea7.openstereo"

    @Test
    fun manifestDeclaresNoPermissionsAndNoInternet() {
        val info = context.packageManager.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS)
        val internal = "$packageName.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
        for (permission in info.requestedPermissions.orEmpty()) {
            assertEquals("Unexpected merged permission", internal, permission)
            val definition = context.packageManager.getPermissionInfo(permission, 0)
            assertEquals(packageName, definition.packageName)
            assertEquals(PermissionInfo.PROTECTION_SIGNATURE, definition.protection)
        }
        assertEquals(
            "INTERNET must not be granted",
            PackageManager.PERMISSION_DENIED,
            context.checkPermission(
                android.Manifest.permission.INTERNET,
                android.os.Process.myPid(),
                android.os.Process.myUid(),
            ),
        )
    }

    @Test
    fun spatialExperimentalApiAndR1001IconMetaArePresent() {
        val appInfo = context.packageManager.getApplicationInfo(packageName, PackageManager.GET_META_DATA)
        val meta = appInfo.metaData
        assertEquals(1, meta?.getInt("pico.spatial.use_experimental_api"))
        assertTrue("icon.3d.list meta missing", meta?.containsKey("icon.3d.list") == true)
        assertTrue("icon.sdf.list meta missing", meta?.containsKey("icon.sdf.list") == true)
    }

    @Test
    fun mainPlanarWindowMetaAndActivityContract() {
        val activityComponent = ComponentName(packageName, "$packageName.platform.OpenActivity")
        val info = context.packageManager.getActivityInfo(activityComponent, PackageManager.GET_META_DATA)
        val meta = info.metaData

        assertEquals("MainPlanarWindow", meta?.getString("pico.spatial.windowcontainer.id"))
        assertEquals(1, meta?.getInt("pico.spatial.windowcontainer.style"))
        assertEquals("1040x740", meta?.getString("pico.spatial.windowcontainer.defaultsize"))
        assertEquals("dp", meta?.getString("pico.spatial.windowcontainer.defaultsize.unit"))
        assertEquals(1, meta?.getInt("pico.spatial.windowcontainer.worldscaletype"))
        assertEquals(1, meta?.getInt("pico.spatial.windowcontainer.materialbackground"))

        assertEquals(ActivityInfo.LAUNCH_SINGLE_TASK, info.launchMode)
        val requiredBits = listOf(
            ActivityInfo.CONFIG_SCREEN_SIZE,
            ActivityInfo.CONFIG_SMALLEST_SCREEN_SIZE,
            ActivityInfo.CONFIG_SCREEN_LAYOUT,
            ActivityInfo.CONFIG_ORIENTATION,
            ActivityInfo.CONFIG_DENSITY,
            ActivityInfo.CONFIG_UI_MODE,
            ActivityInfo.CONFIG_KEYBOARD_HIDDEN,
            ActivityInfo.CONFIG_KEYBOARD,
        )
        requiredBits.forEach { bit ->
            assertTrue("configChanges must cover bit $bit", info.configChanges and bit != 0)
        }
    }

    @Test
    fun viewAndSendContentFiltersResolveToThisActivity() {
        val pm = context.packageManager

        val view = Intent(Intent.ACTION_VIEW)
            .setDataAndType(Uri.parse("content://provider.example/media"), "video/*")
        assertTrue(
            "VIEW video/* must resolve to OpenStereo",
            pm.queryIntentActivities(view, 0).any { it.activityInfo.packageName == packageName },
        )

        val viewImage = Intent(Intent.ACTION_VIEW)
            .setDataAndType(Uri.parse("content://provider.example/photo"), "image/*")
        assertTrue(
            "VIEW image/* must resolve to OpenStereo",
            pm.queryIntentActivities(viewImage, 0).any { it.activityInfo.packageName == packageName },
        )

        val send = Intent(Intent.ACTION_SEND).setType("image/*")
        assertTrue(
            "SEND image/* must resolve to OpenStereo",
            pm.queryIntentActivities(send, 0).any { it.activityInfo.packageName == packageName },
        )
    }
}
