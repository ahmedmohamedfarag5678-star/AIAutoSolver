package com.aiautosolver

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aiautosolver.ui.screens.AutoSolverScreen
import com.aiautosolver.ui.theme.AIAutoSolverTheme
import com.aiautosolver.ui.viewmodel.SolverViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: SolverViewModel by viewModels()

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.onCameraPermissionChanged(granted)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val hasCamera = hasCameraPermission()
        viewModel.onCameraPermissionChanged(hasCamera)
        if (!hasCamera) {
            requestPermissionLauncher.launch(Manifest.permission.CAMERA)
        }

        setContent {
            AIAutoSolverTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                AutoSolverScreen(
                    uiState = uiState,
                    viewModel = viewModel,
                    onRequestCameraPermission = {
                        requestPermissionLauncher.launch(Manifest.permission.CAMERA)
                    },
                    onOpenAppSettings = {
                        val intent = Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", packageName, null)
                        )
                        startActivity(intent)
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onCameraPermissionChanged(hasCameraPermission())
    }

    private fun hasCameraPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
    }
}
