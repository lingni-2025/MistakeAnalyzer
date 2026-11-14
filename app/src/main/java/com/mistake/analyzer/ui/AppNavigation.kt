package com.mistake.analyzer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.mistake.analyzer.ui.components.HairlineDivider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.mistake.analyzer.R
import com.mistake.analyzer.ui.screens.DetailScreen
import com.mistake.analyzer.ui.screens.EditScreen
import com.mistake.analyzer.ui.screens.AboutScreen
import com.mistake.analyzer.ui.screens.HomeScreen
import com.mistake.analyzer.ui.screens.ListScreen
import com.mistake.analyzer.ui.screens.PracticeScreen
import com.mistake.analyzer.ui.screens.SettingsScreen
import com.mistake.analyzer.ui.screens.StatsScreen
import com.mistake.analyzer.ui.screens.TrashScreen

object AppRoutes {
    const val HOME = "home"
    const val LIST = "list"
    const val STATS = "stats"
    const val SETTINGS = "settings"
    const val TRASH = "trash"
    const val ABOUT = "about"

    const val DETAIL_PATTERN = "detail/{id}"
    const val EDIT_PATTERN = "edit?id={id}"
    const val PRACTICE_PATTERN = "practice/{mistakeId}"

    fun detail(id: Long) = "detail/$id"
    fun edit(id: Long = 0L) = "edit?id=$id"
    fun practice(mistakeId: Long) = "practice/$mistakeId"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MistakeAppRoot(viewModel: MistakeViewModel = viewModel()) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val isTopLevel = currentRoute == AppRoutes.HOME ||
        currentRoute == AppRoutes.LIST ||
        currentRoute == AppRoutes.STATS

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (isTopLevel) {
                IosLargeTitleBar(
                    title = titleFor(currentRoute),
                    // iOS 把主要动作放在导航栏右上角，而不是悬浮按钮；
                    // 悬浮按钮会压住列表最后一行
                    onAdd = if (currentRoute == AppRoutes.STATS) {
                        null
                    } else {
                        { navController.navigate(AppRoutes.edit()) }
                    },
                    onSettings = { navController.navigate(AppRoutes.SETTINGS) }
                )
            }
        },
        bottomBar = {
            if (isTopLevel) {
                Column {
                    // iOS 的标签栏上方是一条发丝线，而不是阴影
                    HairlineDivider(startIndent = 0.dp)
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp
                    ) {
                        NavigationBarItem(
                            selected = currentRoute == AppRoutes.HOME,
                            onClick = { navController.switchTab(AppRoutes.HOME) },
                            icon = {
                                Icon(painterResource(R.drawable.ic_home), contentDescription = null)
                            },
                            label = { Text("概览", style = MaterialTheme.typography.labelSmall) },
                            colors = iosTabColors()
                        )
                        NavigationBarItem(
                            selected = currentRoute == AppRoutes.LIST,
                            onClick = { navController.switchTab(AppRoutes.LIST) },
                            icon = {
                                Icon(painterResource(R.drawable.ic_book), contentDescription = null)
                            },
                            label = { Text("错题本", style = MaterialTheme.typography.labelSmall) },
                            colors = iosTabColors()
                        )
                        NavigationBarItem(
                            selected = currentRoute == AppRoutes.STATS,
                            onClick = { navController.switchTab(AppRoutes.STATS) },
                            icon = {
                                Icon(painterResource(R.drawable.ic_stats), contentDescription = null)
                            },
                            label = { Text("统计", style = MaterialTheme.typography.labelSmall) },
                            colors = iosTabColors()
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = AppRoutes.HOME,
            modifier = Modifier.padding(padding)
        ) {
            composable(AppRoutes.HOME) {
                HomeScreen(
                    viewModel = viewModel,
                    onOpenDetail = { id -> navController.navigate(AppRoutes.detail(id)) },
                    onOpenList = { navController.switchTab(AppRoutes.LIST) }
                )
            }
            composable(AppRoutes.LIST) {
                ListScreen(
                    viewModel = viewModel,
                    onOpenDetail = { id -> navController.navigate(AppRoutes.detail(id)) }
                )
            }
            composable(AppRoutes.STATS) {
                StatsScreen(viewModel = viewModel)
            }
            composable(AppRoutes.SETTINGS) {
                SettingsScreen(
                    viewModel = viewModel,
                    onBack = { navController.popBackStack() },
                    onOpenTrash = { navController.navigate(AppRoutes.TRASH) },
                    onOpenAbout = { navController.navigate(AppRoutes.ABOUT) }
                )
            }
            composable(AppRoutes.ABOUT) {
                AboutScreen(onBack = { navController.popBackStack() })
            }
            composable(AppRoutes.TRASH) {
                TrashScreen(
                    viewModel = viewModel,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(
                route = AppRoutes.DETAIL_PATTERN,
                arguments = listOf(navArgument("id") { type = NavType.LongType })
            ) { entry ->
                val id = entry.arguments?.getLong("id") ?: 0L
                DetailScreen(
                    viewModel = viewModel,
                    recordId = id,
                    onBack = { navController.popBackStack() },
                    onEdit = { recordId -> navController.navigate(AppRoutes.edit(recordId)) },
                    onPractice = { recordId -> navController.navigate(AppRoutes.practice(recordId)) }
                )
            }
            composable(
                route = AppRoutes.EDIT_PATTERN,
                arguments = listOf(
                    navArgument("id") {
                        type = NavType.LongType
                        defaultValue = 0L
                    }
                )
            ) { entry ->
                val id = entry.arguments?.getLong("id") ?: 0L
                EditScreen(
                    viewModel = viewModel,
                    recordId = id,
                    onDone = { navController.popBackStack() }
                )
            }
            composable(
                route = AppRoutes.PRACTICE_PATTERN,
                arguments = listOf(navArgument("mistakeId") { type = NavType.LongType })
            ) { entry ->
                val id = entry.arguments?.getLong("mistakeId") ?: 0L
                PracticeScreen(
                    viewModel = viewModel,
                    mistakeId = id,
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }

    val startupError by viewModel.startupError.collectAsStateWithLifecycle()
    val startupMessage = startupError
    if (startupMessage != null) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissStartupError() },
            title = { Text("本地数据读取失败") },
            text = { Text(startupMessage) },
            confirmButton = {
                TextButton(onClick = { viewModel.dismissStartupError() }) { Text("知道了") }
            }
        )
    }
}

private fun titleFor(route: String?): String = when (route) {
    AppRoutes.LIST -> "错题本"
    AppRoutes.STATS -> "统计分析"
    else -> "错题分析"
}

/** 切换底部导航页签，避免重复入栈。 */
private fun NavHostController.switchTab(route: String) {
    navigate(route) {
        popUpTo(graph.startDestinationId) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/**
 * iOS 的大标题导航。
 *
 * 与 Material 的 TopAppBar 有两点不同：标题是左对齐的大字（34pt 加粗），
 * 而且是不带高度约束的自定义行 —— TopAppBar 的固定高度会把这么大的字裁掉。
 */
@Composable
private fun IosLargeTitleBar(
    title: String,
    onAdd: (() -> Unit)?,
    onSettings: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .padding(start = 16.dp, end = 2.dp, top = 4.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f)
        )
        if (onAdd != null) {
            IconButton(onClick = onAdd) {
                Icon(
                    painter = painterResource(R.drawable.ic_add),
                    contentDescription = "录入错题",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
        IconButton(onClick = onSettings) {
            Icon(
                painter = painterResource(R.drawable.ic_settings),
                contentDescription = "设置",
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}

/**
 * iOS 标签栏的选中态：只有图标与文字变色，没有 Material 的胶囊指示器。
 */
@Composable
private fun iosTabColors() = NavigationBarItemDefaults.colors(
    selectedIconColor = MaterialTheme.colorScheme.primary,
    selectedTextColor = MaterialTheme.colorScheme.primary,
    indicatorColor = Color.Transparent,
    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
)
