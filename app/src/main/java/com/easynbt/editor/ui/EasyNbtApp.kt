package com.easynbt.editor.ui

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.easynbt.editor.ui.screens.AboutScreen
import com.easynbt.editor.ui.screens.BackupsScreen
import com.easynbt.editor.ui.screens.EditorScreen
import com.easynbt.editor.ui.screens.EntityScreen
import com.easynbt.editor.ui.screens.HomeScreen
import com.easynbt.editor.ui.screens.IconGalleryScreen
import com.easynbt.editor.ui.screens.MapScreen
import com.easynbt.editor.ui.screens.PresetLibraryScreen
import com.easynbt.editor.ui.screens.StructureScreen
import com.easynbt.editor.ui.screens.ToolsScreen

@Composable
fun EasyNbtApp(vm: EditorViewModel) {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = "home") {
        composable("home") {
            HomeScreen(
                vm = vm,
                onOpenWorld = { source ->
                    vm.openWorld(source)
                    nav.navigate("editor")
                },
                onOpenPresets = { nav.navigate("presets") },
                onOpenBackups = { nav.navigate("backups") },
                onOpenAbout = { nav.navigate("about") },
                onOpenIcons = { nav.navigate("icons") }
            )
        }
        composable("editor") {
            EditorScreen(vm = vm, onBack = {
                vm.closeWorld()
                nav.popBackStack()
            }, onOpenMap = { nav.navigate("map") },
                onOpenEntities = { nav.navigate("entities") },
                onOpenTools = { nav.navigate("tools") },
                onOpenStructure = { nav.navigate("structure") })
        }
        composable("map") {
            MapScreen(vm = vm, onBack = { nav.popBackStack() })
        }
        composable("tools") {
            ToolsScreen(vm = vm, onBack = { nav.popBackStack() })
        }
        composable("structure") {
            StructureScreen(vm = vm, onBack = { nav.popBackStack() })
        }
        composable("entities") {
            EntityScreen(vm = vm, onBack = { nav.popBackStack() })
        }
        composable("presets") {
            PresetLibraryScreen(vm = vm, onBack = { nav.popBackStack() })
        }
        composable("backups") {
            BackupsScreen(vm = vm, onBack = { nav.popBackStack() })
        }
        composable("about") {
            AboutScreen(onBack = { nav.popBackStack() })
        }
        composable("icons") {
            IconGalleryScreen(onBack = { nav.popBackStack() })
        }
    }
}
