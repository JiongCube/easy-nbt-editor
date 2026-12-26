package com.easynbt.editor.ui

import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.ViewModelProvider
import com.easynbt.editor.access.ShizukuShell
import com.easynbt.editor.data.ItemIconRegistry
import com.easynbt.editor.ui.i18n.I18n
import rikka.shizuku.Shizuku

class MainActivity : ComponentActivity() {

    private val vm: EditorViewModel by lazy {
        ViewModelProvider(this)[EditorViewModel::class.java]
    }

    private val permissionListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == ShizukuShell.REQUEST_CODE_PERMISSION) {
            vm.onShizukuPermissionResult(grantResult == PackageManager.PERMISSION_GRANTED)
        }
    }

    private val binderListener = Shizuku.OnBinderReceivedListener {
        vm.onShizukuPermissionResult(ShizukuShell.isGranted())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        I18n.init(application)
        ItemIconRegistry.ensureLoaded(applicationContext)
        Shizuku.addRequestPermissionResultListener(permissionListener)
        Shizuku.addBinderReceivedListenerSticky(binderListener)
        setContent {
            EasyNbtTheme {
                EasyNbtApp(vm)
            }
        }
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(permissionListener)
        Shizuku.removeBinderReceivedListener(binderListener)
        super.onDestroy()
    }
}
