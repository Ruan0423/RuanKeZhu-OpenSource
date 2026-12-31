package com.ruankezhu.app

//noinspection UsingMaterialAndMaterial3Libraries
//noinspection UsingMaterialAndMaterial3Libraries
//noinspection UsingMaterialAndMaterial3Libraries
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.baidu.location.LocationClient
import com.baidu.mapapi.SDKInitializer
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import com.ruankezhu.app.api.ChaoxingCourseHelper
import com.ruankezhu.app.api.ChaoxingFaceHelper
import com.ruankezhu.app.api.ChaoxingHttpClient
import com.ruankezhu.app.api.ChaoxingHttpRequesterPool
import com.ruankezhu.app.components.CenterCircularProgressIndicator
import com.ruankezhu.app.components.CloneSessionTips
import com.ruankezhu.app.components.FavoriteLocationSettingComponent
import com.ruankezhu.app.components.FavoriteLocationSettingDestination
import com.ruankezhu.app.components.chaoxingClientInfo
import com.ruankezhu.app.entity.ChaoxingClientInfo
import com.ruankezhu.app.entity.ChaoxingCourseEntity
import com.ruankezhu.app.entity.ChaoxingEasemobIMGroup
import com.ruankezhu.app.entity.ChaoxingSignActivityEntity
import com.ruankezhu.app.entity.NavigationBarItemData
import com.ruankezhu.app.entity.SignPlatform
import com.ruankezhu.app.screen.CourseDetailDestination
import com.ruankezhu.app.screen.CourseDetailScreen
import com.ruankezhu.app.screen.CourseListDestination
import com.ruankezhu.app.screen.CourseListScreen
import com.ruankezhu.app.screen.FaceManagementDestination
import com.ruankezhu.app.screen.FaceManagementScreen
import com.ruankezhu.app.screen.GestureSignDestination
import com.ruankezhu.app.screen.GestureSignScreen
import com.ruankezhu.app.screen.GetLocationDestination
import com.ruankezhu.app.screen.GroupDetailDestination
import com.ruankezhu.app.screen.GroupDetailScreen
import com.ruankezhu.app.screen.GroupListDestination
import com.ruankezhu.app.screen.GroupListScreen
import com.ruankezhu.app.screen.LocationSignScreen
import com.ruankezhu.app.screen.LoginPage
import com.ruankezhu.app.screen.OtherUserDestination
import com.ruankezhu.app.screen.OtherUserGraphDestination
import com.ruankezhu.app.screen.OtherUserScreen
import com.ruankezhu.app.screen.PasswordSignDestination
import com.ruankezhu.app.screen.PasswordSignScreen
import com.ruankezhu.app.screen.PhotoSignDestination
import com.ruankezhu.app.screen.PhotoSignScreen
import com.ruankezhu.app.screen.MountSettingsDestination
import com.ruankezhu.app.screen.MountSettingsScreen
import com.ruankezhu.app.screen.QRCodeSignDestination
import com.ruankezhu.app.screen.QRCodeSignScreen
import com.ruankezhu.app.screen.SettingDestination
import com.ruankezhu.app.screen.SettingGraphDestination
import com.ruankezhu.app.screen.SettingScreen
import com.ruankezhu.app.screen.SignGraphDestination
import com.ruankezhu.app.screen.SignHomeDestination
import com.ruankezhu.app.screen.SignHomeScreen
import com.ruankezhu.app.screen.isAlwaysForceSign
import com.ruankezhu.app.ui.theme.AirBackground
import com.ruankezhu.app.ui.theme.AppColors
import com.ruankezhu.app.ui.theme.GlassPill
import com.ruankezhu.app.ui.theme.PillShape
import com.ruankezhu.app.ui.theme.RuankezhuTheme
import com.ruankezhu.app.utilities.ChaoxingUserSessionOutdatedException
import com.ruankezhu.app.utilities.LocalImageLoader
import com.ruankezhu.app.utilities.LocalSnackbarHostState
import com.ruankezhu.app.utilities.SignMonitorPresence
import com.ruankezhu.app.utilities.chaoxingDataStore
import com.ruankezhu.app.utilities.isDevelopedMode
import com.ruankezhu.app.utilities.requirePredictable
import com.ruankezhu.app.utilities.reportIgnored
import com.ruankezhu.app.utilities.toastReport
import kotlinx.coroutines.CancellationException
import kotlin.reflect.typeOf

class MainActivity : ComponentActivity() {
    companion object {
        const val INTENT_EXTRA_EXIT_FLAG = "intent_extra_exit_flag"
        private const val CHAOXING_INIT_TIMEOUT_MS = 10_000L
    }

    private var pendingSignRequest by mutableStateOf<ExternalSignRequest?>(null)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingSignRequest = intent.parseExternalSignRequest()
        enableEdgeToEdge()
        setContent {
            val hapticFeedback = LocalHapticFeedback.current
            val navController = rememberNavController()
            var selectedSignPlatform by rememberSaveable { mutableStateOf(SignPlatform.CHAOXING) }
            var isLoggedIn by remember { mutableStateOf(false) }
            var loginFailurePhoneNumber by remember { mutableStateOf<String?>(null) }
            var destination by remember { mutableStateOf<Any?>(SignGraphDestination) }
            var isChaoxingClientReady by remember { mutableStateOf(false) }
            var pendingBottomNavigation by remember { mutableStateOf<(() -> Unit)?>(null) }
            val snackbarHostState = remember { SnackbarHostState() }
            RuankezhuTheme {
                CompositionLocalProvider(LocalSnackbarHostState provides snackbarHostState) {
                    AirBackground {
                    Scaffold(
                        containerColor = Color.Transparent,
                        snackbarHost = {
                            SnackbarHost(
                                hostState = snackbarHostState,
                                modifier = Modifier.zIndex(9999f)
                            )
                        },
                        bottomBar = {
                            val navBackStackEntry by navController.currentBackStackEntryAsState()
                            val currentDestination = navBackStackEntry?.destination
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                                    .padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
                            ) {
                                GlassPill(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(64.dp),
                                    padding = PaddingValues(6.dp)
                                ) {
                                    remember {
                                        listOf(
                                            NavigationBarItemData(
                                                SignGraphDestination,
                                                "签到",
                                                R.drawable.ic_clipboard_pen_line
                                            ),
                                            NavigationBarItemData(
                                                MountSettingsDestination,
                                                "挂载配置",
                                                R.drawable.ic_user_round_cog
                                            )
                                        )
                                    }.forEach { item ->
                                        val isSelected =
                                            currentDestination?.hierarchy?.any { it.hasRoute(item.destination::class) } == true
                                        val itemColor by animateColorAsState(
                                            targetValue = if (isSelected) Color.White else AppColors.Titanium,
                                            animationSpec = tween(300)
                                        )
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight()
                                                .padding(horizontal = 2.dp)
                                                .clip(PillShape)
                                                .background(
                                                    if (isSelected) AppColors.Ink.copy(alpha = 0.92f) else Color.Transparent,
                                                    PillShape
                                                )
                                                .clickable {
                                                    if (destination != null) {
                                                        hapticFeedback.performHapticFeedback(
                                                            HapticFeedbackType.ContextClick
                                                        )
                                                        val navigate: () -> Unit = {
                                                            runCatching {
                                                                if (isSelected) {
                                                                    navController.navigate(item.destination) {
                                                                        popUpTo(item.destination) {
                                                                            inclusive = false
                                                                        }
                                                                        launchSingleTop = true
                                                                    }
                                                                } else {
                                                                    navController.navigate(item.destination) {
                                                                        popUpTo(navController.graph.findStartDestination().id) {
                                                                            saveState = true
                                                                        }
                                                                        launchSingleTop = true
                                                                        restoreState = true
                                                                    }
                                                                }
                                                            }.onFailure {
                                                                it.reportIgnored()
                                                                it.printStackTrace()
                                                            }
                                                        }
                                                        val isSignGraphTarget =
                                                            item.destination == SignGraphDestination
                                                        val isOnSignGraph =
                                                            currentDestination?.hierarchy?.any {
                                                                it.hasRoute(SignGraphDestination::class)
                                                            } == true
                                                        if (!isSignGraphTarget && isOnSignGraph &&
                                                            SignMonitorPresence.isAnyRunning()
                                                        ) {
                                                            pendingBottomNavigation = navigate
                                                        } else {
                                                            navigate()
                                                        }
                                                    }
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                Icon(
                                                    painterResource(item.iconRes),
                                                    contentDescription = item.name,
                                                    modifier = Modifier.size(22.dp),
                                                    tint = itemColor
                                                )
                                                Spacer(modifier = Modifier.size(2.dp))
                                                Text(
                                                    item.name,
                                                    fontSize = 12.sp,
                                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                                    color = itemColor
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    ) { innerPadding ->
                        Column(
                            modifier = Modifier
                                .padding(innerPadding)
                                .fillMaxSize()
                        ) {
                            val imageLoader = remember {
                                ImageLoader.Builder(applicationContext).components {
                                    add(
                                        OkHttpNetworkFetcherFactory(
                                            callFactory = {
                                                ChaoxingHttpClient.instance?.okHttpClient
                                                    ?: OkHttpClient()
                                            })
                                    )
                                }.diskCache {
                                    DiskCache.Builder()
                                        .directory(applicationContext.cacheDir.resolve("image_cache"))
                                        .maxSizePercent(0.02)
                                        .build()
                                }.crossfade(true).build()
                            }
                            CompositionLocalProvider(LocalImageLoader provides imageLoader) {
                                LaunchedEffect(Unit) {
                                    val datastore = runCatching {
                                        withContext(Dispatchers.IO) {
                                            applicationContext.chaoxingDataStore.data.first()
                                        }
                                    }.getOrElse { throwable ->
                                        if (throwable is CancellationException) throw throwable
                                        null
                                    }
                                    if (datastore == null) {
                                        isChaoxingClientReady = true
                                        return@LaunchedEffect
                                    }
                                    ChaoxingHttpRequesterPool.initialize(datastore.otherUsersList)
                                    ChaoxingFaceHelper.storedFaceRecognitionImages.setValue(
                                        datastore.faceRecognitionConfiguresMap.mapValues { it.value.imagesList }
                                    )
                                    LocationClient.setAgreePrivacy(true)
                                    SDKInitializer.setAgreePrivacy(applicationContext, true)
                                    chaoxingClientInfo = ChaoxingClientInfo.resolve(
                                        datastore.preferences.customizedUserAgent,
                                        datastore.preferences.customizedPackageName
                                    )
                                    isDevelopedMode = datastore.preferences.isDevelopedMode
                                    isAlwaysForceSign = datastore.preferences.alwaysForceSign
                                    if (!datastore.hasLoginSession()) {
                                        isChaoxingClientReady = true
                                        return@LaunchedEffect
                                    }
                                    isLoggedIn = true
                                    var attempts = 0
                                    while (attempts < 2) {
                                        val result = withContext(Dispatchers.IO) {
                                            runCatching {
                                                withTimeoutOrNull(CHAOXING_INIT_TIMEOUT_MS) {
                                                    ChaoxingHttpClient.loadFromDataStore(
                                                        datastore,
                                                        applicationContext
                                                    )
                                                }
                                            }
                                        }
                                        val failure = result.exceptionOrNull()
                                        if (failure != null) {
                                            if (failure is CancellationException) throw failure
                                            failure.printStackTrace()
                                            if (failure is ChaoxingUserSessionOutdatedException) {
                                                isLoggedIn = false
                                                loginFailurePhoneNumber =
                                                    datastore.loginSession.phoneNumber
                                                break
                                            }
                                        } else if (result.getOrNull() != null) {
                                            break
                                        }
                                        attempts += 1
                                        if (attempts < 2) delay(3_000L)
                                    }
                                    if (isLoggedIn && ChaoxingHttpClient.instance == null) {
                                        Toast.makeText(
                                            applicationContext,
                                            "学习通资料刷新失败，可稍后重试。",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                    isChaoxingClientReady = true
                                }
                                if (destination == null) {
                                    CenterCircularProgressIndicator(isDelay = false)
                                } else {
                                    val coroutineScope = rememberCoroutineScope()
                                    val isCloning =
                                        ChaoxingHttpClient.cloneInstance != null
                                    val exitCloneMode = {
                                        hapticFeedback.performHapticFeedback(
                                            HapticFeedbackType.ContextClick
                                        )
                                        ChaoxingHttpClient.exitCloning(
                                            coroutineScope,
                                            snackbarHostState
                                        )
                                        navController.navigate(SignHomeDestination) {
                                            popUpTo(navController.graph.id) {
                                                inclusive = true
                                            }
                                        }
                                    }
                                    var showExitCloneDialog by remember { mutableStateOf(false) }
                                    val navBackStackEntry by navController.currentBackStackEntryAsState()
                                    val isInSignGraph =
                                        navBackStackEntry?.destination?.hierarchy?.any {
                                            it.hasRoute(SignGraphDestination::class)
                                        } == true
                                    BackHandler(
                                        enabled = isCloning &&
                                                navBackStackEntry?.destination?.hasRoute(
                                                    OtherUserDestination::class
                                                ) == true &&
                                                navController.previousBackStackEntry == null
                                    ) {
                                        showExitCloneDialog = true
                                    }
                                    Column(modifier = Modifier.fillMaxSize()) {
                                        AnimatedVisibility(
                                            isCloning && isInSignGraph,
                                            enter = slideInVertically(
                                                animationSpec = tween(300), initialOffsetY = { -it }
                                            ) + fadeIn(
                                                animationSpec = tween(300)
                                            ),
                                            exit = slideOutVertically(
                                                animationSpec = tween(300), targetOffsetY = { -it }
                                            ) + fadeOut(
                                                animationSpec = tween(300)
                                            )
                                        ) {
                                            CloneSessionTips(onExitCloning = exitCloneMode)
                                        }
                                        NavHost(
                                            navController,
                                            destination!!,
                                            enterTransition = {
                                                slideInHorizontally(
                                                    initialOffsetX = { it }
                                                )
                                            },
                                            exitTransition = {
                                                slideOutHorizontally(
                                                    targetOffsetX = { -it / 2 }
                                                ) + scaleOut(
                                                    targetScale = 0.7f
                                                ) + fadeOut()
                                            },
                                            popEnterTransition = {
                                                slideInHorizontally(
                                                    initialOffsetX = { -it / 2 }
                                                ) + scaleIn(
                                                    initialScale = 0.7f
                                                ) + fadeIn()
                                            },
                                            popExitTransition = {
                                                slideOutHorizontally(
                                                    targetOffsetX = { it }
                                                )
                                            },
                                            predictivePopEnterTransition = {
                                                slideInHorizontally(
                                                    initialOffsetX = { -it / 2 }
                                                ) + scaleIn(
                                                    initialScale = 0.7f
                                                ) + fadeIn()
                                            },
                                            predictivePopExitTransition = {
                                                slideOutHorizontally(
                                                    targetOffsetX = { it }
                                                )
                                            },
                                        ) {
                                            val courseListContent: @Composable (CourseListDestination) -> Unit =
                                                { courseListDestination ->
                                                    CourseListScreen(
                                                        courseListDestination,
                                                        navToDetailDestination = {
                                                            navController.navigate(it)
                                                        },
                                                        navToSignActivityDestination = {
                                                            navController.navigate(it)
                                                        },
                                                        navToLoginDestination = {
                                                            isLoggedIn = false
                                                            loginFailurePhoneNumber =
                                                                ChaoxingHttpClient.instance?.phoneNumber
                                                            navController.navigate(SignHomeDestination) {
                                                                popUpTo<SignHomeDestination> {
                                                                    inclusive = false
                                                                }
                                                                launchSingleTop = true
                                                            }
                                                        },
                                                        navToGroupDestination = {
                                                            navController.navigate(
                                                                GroupListDestination(
                                                                    it
                                                                )
                                                            )
                                                        },
                                                        navToOtherUserDestination = {
                                                            navController.navigate(
                                                                OtherUserGraphDestination
                                                            )
                                                        },
                                                        navToFavoriteLocationSettingDestination = {
                                                            navController.navigate(
                                                                FavoriteLocationSettingDestination
                                                            )
                                                        },
                                                        navToFaceManagementDestination = {
                                                            navController.navigate(
                                                                FaceManagementDestination
                                                            )
                                                        })
                                                }
                                            navigation<SignGraphDestination>(startDestination = SignHomeDestination) {
                                                composable<SignHomeDestination> {
                                                    SignHomeScreen(
                                                        selectedPlatform = selectedSignPlatform,
                                                        onSelectPlatform = {
                                                            selectedSignPlatform = it
                                                        },
                                                        isShowSettings = selectedSignPlatform == SignPlatform.CHAOXING,
                                                        onOpenSettings = {
                                                            navController.navigate(SettingDestination)
                                                        }
                                                    ) {
                                                        when {
                                                            isLoggedIn -> courseListContent(
                                                                CourseListDestination(false)
                                                            )

                                                            else -> LoginPage(
                                                                failureNetworkRedirectPhoneNumber = loginFailurePhoneNumber
                                                            ) {
                                                                isLoggedIn = true
                                                                loginFailurePhoneNumber = null
                                                            }
                                                        }
                                                    }
                                                }
                                                composable<CourseListDestination> { entry ->
                                                    courseListContent(entry.toRoute())
                                                }
                                                composable<GroupDetailDestination>(
                                                    typeMap = mapOf(
                                                        typeOf<List<ChaoxingEasemobIMGroup>>() to ChaoxingEasemobIMGroup.ChaoxingEasemobIMGroupListNavType
                                                    )
                                                ) {
                                                    GroupDetailScreen(
                                                        it.toRoute(),
                                                        navToGroupListDestination = {
                                                            navController.navigateUp()
                                                        },
                                                        onSignAction = {
                                                            navController.navigate(it)
                                                        })
                                                }

                                                composable<GroupListDestination> {
                                                    GroupListScreen(
                                                        it.toRoute(),
                                                        navToGroupDetail = { destination ->
                                                            navController.navigate(destination)
                                                        },
                                                        navBack = {
                                                            navController.navigateUp()
                                                        }
                                                    )
                                                }

                                                composable<QRCodeSignDestination> { entry ->
                                                    QRCodeSignScreen(
                                                        entry.toRoute(),
                                                        navToOtherSign = {
                                                            navController.navigate(it)
                                                        },
                                                        navToOtherUser = {
                                                            navController.navigate(
                                                                OtherUserGraphDestination
                                                            )
                                                        }) {
                                                        navController.navigateUp()
                                                    }
                                                }

                                                composable<GetLocationDestination>(
                                                    typeMap = mapOf(
                                                        typeOf<ChaoxingSignActivityEntity>() to ChaoxingSignActivityEntity.SignActivityNavType
                                                    )
                                                ) {
                                                    LocationSignScreen(
                                                        it.toRoute(), navToOtherSign = {
                                                            navController.navigate(it)
                                                        },
                                                        navToCourseDetailDestination = {
                                                            navController.navigateUp()
                                                        }) {
                                                        navController.navigate(
                                                            OtherUserGraphDestination
                                                        )
                                                    }
                                                }

                                                composable<CourseDetailDestination>(
                                                    typeMap = mapOf(
                                                        typeOf<List<ChaoxingCourseEntity>>() to ChaoxingCourseEntity.Companion.ChaoxingCourseEntityListNavType
                                                    )
                                                ) {
                                                    CourseDetailScreen(
                                                        it.toRoute(),
                                                        navToSignerDestination = { destination ->
                                                            navController.navigate(destination)
                                                        },
                                                        navToNonCloningListDestination = {
                                                            navController.navigate(
                                                                SignHomeDestination
                                                            ) {
                                                                popUpTo<SignHomeDestination>()
                                                            }
                                                        },
                                                        navToGroupDetailDestination = {
                                                            navController.navigate(it)
                                                        }) {
                                                        navController.navigateUp()
                                                    }
                                                }

                                                composable<PhotoSignDestination> {
                                                    PhotoSignScreen(it.toRoute(), navToOtherSign = {
                                                        navController.navigate(it)
                                                    }, navBack = {
                                                        navController.navigateUp()
                                                    }) {
                                                        navController.navigate(
                                                            OtherUserGraphDestination
                                                        )
                                                    }
                                                }

                                                composable<GestureSignDestination> { route ->
                                                    GestureSignScreen(
                                                        route.toRoute(), navToOtherSign = {
                                                            navController.navigate(it)
                                                        },
                                                        navToCourseDetailDestination = {
                                                            navController.navigateUp()
                                                        }) {
                                                        navController.navigate(
                                                            OtherUserGraphDestination
                                                        )
                                                    }
                                                }

                                                composable<PasswordSignDestination> { route ->
                                                    PasswordSignScreen(
                                                        route.toRoute(), navToOtherSign = {
                                                            navController.navigate(it)
                                                        },
                                                        navToCourseDetailDestination = {
                                                            navController.navigateUp()
                                                        }) {
                                                        navController.navigate(
                                                            OtherUserGraphDestination
                                                        )
                                                    }
                                                }
                                            }

                                            navigation<OtherUserGraphDestination>(startDestination = OtherUserDestination) {
                                                composable<OtherUserDestination> {
                                                    OtherUserScreen(naviCloneCourseListScreen = {
                                                        navController.navigate(OtherUserDestination) {
                                                            popUpTo(navController.graph.id) {
                                                                inclusive = true
                                                            }
                                                            launchSingleTop = true
                                                        }
                                                        navController.navigate(
                                                            CourseListDestination(
                                                                true
                                                            )
                                                        )
                                                    }) {
                                                        navController.navigateUp()
                                                    }
                                                }
                                            }

                                            navigation<SettingGraphDestination>(startDestination = SettingDestination) {
                                                composable<SettingDestination> {
                                                    SettingScreen(
                                                        naviToLoginScreen = {
                                                            isLoggedIn = false
                                                            selectedSignPlatform = SignPlatform.CHAOXING
                                                            navController.navigate(SignHomeDestination) {
                                                                popUpTo<SignHomeDestination> {
                                                                    inclusive = false
                                                                }
                                                                launchSingleTop = true
                                                            }
                                                        },
                                                        naviToFavoriteLocationSetting = {
                                                            navController.navigate(
                                                                FavoriteLocationSettingDestination
                                                            )
                                                        }
                                                    )
                                                }
                                                composable<FavoriteLocationSettingDestination>(
                                                    enterTransition = {
                                                        slideInHorizontally(
                                                            initialOffsetX = { it },
                                                            animationSpec = tween(300)
                                                        )
                                                    },
                                                    exitTransition = {
                                                        slideOutHorizontally(
                                                            animationSpec = tween(300),
                                                            targetOffsetX = { -it }
                                                        )
                                                    },
                                                    popEnterTransition = {
                                                        slideInHorizontally(
                                                            initialOffsetX = { -it },
                                                            animationSpec = tween(300)
                                                        )
                                                    },
                                                    popExitTransition = {
                                                        slideOutHorizontally(
                                                            animationSpec = tween(400),
                                                            targetOffsetX = { (it * 1.5).toInt() }
                                                        )
                                                    }
                                                ) {
                                                    FavoriteLocationSettingComponent(
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                }
                                                composable<FaceManagementDestination>(
                                                    enterTransition = {
                                                        slideInHorizontally(
                                                            initialOffsetX = { it },
                                                            animationSpec = tween(300)
                                                        )
                                                    },
                                                    exitTransition = {
                                                        slideOutHorizontally(
                                                            animationSpec = tween(300),
                                                            targetOffsetX = { -it }
                                                        )
                                                    },
                                                    popEnterTransition = {
                                                        slideInHorizontally(
                                                            initialOffsetX = { -it },
                                                            animationSpec = tween(300)
                                                        )
                                                    },
                                                    popExitTransition = {
                                                        slideOutHorizontally(
                                                            animationSpec = tween(400),
                                                            targetOffsetX = { (it * 1.5).toInt() }
                                                        )
                                                    }
                                                ) {
                                                    FaceManagementScreen(
                                                        navBack = {
                                                            navController.navigateUp()
                                                        }
                                                    )
                                                }
                                            }


                                            composable<MountSettingsDestination> {
                                                MountSettingsScreen()
                                            }

                                        }
                                        LaunchedEffect(
                                            pendingSignRequest,
                                            destination,
                                            isChaoxingClientReady
                                        ) {
                                            val request =
                                                pendingSignRequest ?: return@LaunchedEffect
                                            if (destination == null || !isChaoxingClientReady) {
                                                return@LaunchedEffect
                                            }
                                            pendingSignRequest = null
                                            if (ChaoxingHttpClient.instance == null) {
                                                Toast.makeText(
                                                    applicationContext,
                                                    "请先登录学习通",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                                return@LaunchedEffect
                                            }
                                            selectedSignPlatform = SignPlatform.CHAOXING
                                            runCatching {
                                                val client = ChaoxingHttpClient.instance
                                                requirePredictable(client != null) {
                                                    "请先登录学习通"
                                                }
                                                val classId = request.classId
                                                requirePredictable(classId != null && classId > 0) {
                                                    "跳转签到列表必须传递 classId"
                                                }
                                                val courseId = request.courseId
                                                requirePredictable(courseId != null && courseId > 0) {
                                                    "跳转签到列表必须传递 courseId"
                                                }
                                                val fid = request.fid
                                                requirePredictable(fid != null && fid > 0) {
                                                    "跳转签到列表必须传递 fid"
                                                }
                                                val activeId = request.activeId
                                                val signType = request.signType
                                                requirePredictable((activeId == null) == (signType == null)) {
                                                    "跳转签到事件必须同时传递 signType 和 activeId"
                                                }
                                                if (client.configuredFid != fid) {
                                                    client.updateConfiguredFid(
                                                        applicationContext,
                                                        fid
                                                    )
                                                }
                                                if (activeId != null && signType != null) {
                                                    val signDestination =
                                                        ExternalSignEntry.destinationOf(
                                                            activeId, classId, courseId, signType
                                                        )
                                                    requirePredictable(signDestination != null) {
                                                        "不支持的 signType: $signType"
                                                    }
                                                    navController.navigate(signDestination)
                                                } else {
                                                    val courseName = request.courseName
                                                        ?: runCatching {
                                                            ChaoxingCourseHelper.queryClassName(
                                                                client,
                                                                classId
                                                            )
                                                        }.getOrDefault("")
                                                    val course = ChaoxingCourseEntity(
                                                        courseName = courseName,
                                                        teacherName = null,
                                                        courseId = courseId,
                                                        classId = classId,
                                                        className = courseName,
                                                        imageUrl = "",
                                                        schools = null,
                                                        isCloneSession = false
                                                    )
                                                    navController.navigate(
                                                        CourseDetailDestination(listOf(course))
                                                    )
                                                }
                                            }.onFailure {
                                                it.toastReport(applicationContext, "跳转失败")
                                            }
                                        }
                                    }
                                    pendingBottomNavigation?.let { navigate ->
                                        AlertDialog(
                                            onDismissRequest = {
                                                pendingBottomNavigation = null
                                            },
                                            icon = {
                                                Icon(
                                                    painterResource(R.drawable.ic_circle_question_mark),
                                                    contentDescription = null
                                                )
                                            },
                                            title = {
                                                Text("停止监听并离开？")
                                            },
                                            text = {
                                                Text(
                                                    "当前正在监听签到，离开签到页会停止监听，" +
                                                            "可能错过签到提醒。"
                                                )
                                            },
                                            confirmButton = {
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(
                                                        8.dp
                                                    )
                                                ) {
                                                    OutlinedButton(onClick = {
                                                        pendingBottomNavigation = null
                                                    }) {
                                                        Text("取消")
                                                    }
                                                    Button(onClick = {
                                                        pendingBottomNavigation = null
                                                        navigate()
                                                    }) {
                                                        Text("仍要离开")
                                                    }
                                                }
                                            }
                                        )
                                    }
                                    if (showExitCloneDialog) {
                                        AlertDialog(
                                            onDismissRequest = {
                                                showExitCloneDialog = false
                                            },
                                            icon = {
                                                Icon(
                                                    painterResource(R.drawable.ic_circle_question_mark),
                                                    contentDescription = null
                                                )
                                            },
                                            title = {
                                                Text("是否要退出克隆模式？")
                                            },
                                            confirmButton = {
                                                Column(
                                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Row(
                                                        horizontalArrangement = Arrangement.spacedBy(
                                                            8.dp
                                                        )
                                                    ) {
                                                        OutlinedButton(onClick = {
                                                            hapticFeedback.performHapticFeedback(
                                                                HapticFeedbackType.ContextClick
                                                            )
                                                            showExitCloneDialog = false
                                                        }) {
                                                            Text("否")
                                                        }
                                                        Button(onClick = {
                                                            hapticFeedback.performHapticFeedback(
                                                                HapticFeedbackType.ContextClick
                                                            )
                                                            showExitCloneDialog = false
                                                            exitCloneMode()
                                                        }) {
                                                            Text("是")
                                                        }
                                                    }
                                                    TextButton(
                                                        onClick = {
                                                            hapticFeedback.performHapticFeedback(
                                                                HapticFeedbackType.ContextClick
                                                            )
                                                            showExitCloneDialog = false
                                                            finishAffinity()
                                                        },
                                                        modifier = Modifier.align(Alignment.End)
                                                    ) {
                                                        Text("关闭程序")
                                                    }
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        if (intent.getBooleanExtra(INTENT_EXTRA_EXIT_FLAG, false)) {
            finish()
        }
        intent.parseExternalSignRequest()?.let { pendingSignRequest = it }
        super.onNewIntent(intent)
    }
}

