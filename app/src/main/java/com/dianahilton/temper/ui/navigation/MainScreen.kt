package com.dianahilton.temper.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dianahilton.temper.data.discover.Recommender
import com.dianahilton.temper.data.model.ChocolateBar
import com.dianahilton.temper.data.model.DBCommunityEntry
import com.dianahilton.temper.data.model.WishlistItem
import com.dianahilton.temper.ui.addbar.AddBarInitialList
import com.dianahilton.temper.ui.addbar.AddBarRequest
import com.dianahilton.temper.ui.addbar.AddBarResult
import com.dianahilton.temper.ui.addbar.AddBarScreen
import com.dianahilton.temper.ui.community.CommunityBarDetailScreen
import com.dianahilton.temper.ui.community.CommunityScreen
import com.dianahilton.temper.ui.community.CommunityViewModel
import com.dianahilton.temper.ui.discover.DiscoverScreen
import com.dianahilton.temper.ui.home.BarDetailScreen
import com.dianahilton.temper.ui.home.HomeScreen
import com.dianahilton.temper.ui.home.HomeViewModel
import com.dianahilton.temper.ui.moderation.ModerationScreen
import com.dianahilton.temper.ui.notifications.NotificationsScreen
import com.dianahilton.temper.ui.pro.ProUpgradeScreen
import com.dianahilton.temper.ui.settings.SettingsScreen
import com.dianahilton.temper.ui.theme.Temper
import com.dianahilton.temper.ui.theme.absorbPointerInput
import com.dianahilton.temper.ui.wishlist.FullListScreen
import com.dianahilton.temper.ui.wishlist.WishlistDetailScreen
import com.dianahilton.temper.ui.wishlist.WishlistScreen
import com.dianahilton.temper.ui.wishlist.WishlistViewModel

/**
 * The signed-in app shell, ported from the iOS `RootView` (TemperApp.swift). Three
 * tabs — Profile, Discover, Community — sit in a bottom-aligned [Box] with a custom
 * tab bar and an expanding "+" FAB drawn on top, exactly like iOS's `ZStack`.
 *
 * iOS keeps all three NavigationStacks alive and cross-fades them via opacity so a
 * tab's scroll/back state survives a switch; [TabSlot] mirrors that (all bodies stay
 * composed, only the active one is opaque + hit-testable). The FAB lives only on the
 * Profile tab, matching iOS.
 *
 * The Profile tab now hosts the real [HomeScreen]; Discover/Community are still
 * placeholders (and the sheets the FAB opens) until later Step-4 slices. The header
 * gear on HomeScreen is temporarily wired to [onSignOut] so the auth round-trip stays
 * testable until SettingsView is ported.
 */
@Composable
fun MainScreen(
    onSignOut: () -> Unit,
    viewModel: MainViewModel = viewModel(),
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var fabExpanded by remember { mutableStateOf(false) }
    val bulkUploadAvailable by viewModel.bulkUploadAvailable.collectAsState()

    // Hoisted to the shell so the bar-detail overlay shares the home tab's loaded
    // bars and can drive the optimistic delete. iOS pushes BarDetailView onto the
    // My Bars NavigationStack; we render it as a full-screen overlay over the
    // Profile tab instead (the custom tab bar still draws on top, like iOS).
    val homeViewModel: HomeViewModel = viewModel()
    val homeState by homeViewModel.state.collectAsState()
    var detailBar by remember { mutableStateOf<ChocolateBar?>(null) }
    val detailVisible = selectedTab == 0 && detailBar != null

    // Add/Edit screen, presented as a full-screen modal over everything (like the
    // iOS sheet). Non-null while open; the request says new-tried/new-wishlist (from
    // the FAB) or edit-this-bar (from the detail screen).
    var addBarRequest by remember { mutableStateOf<AddBarRequest?>(null) }

    // List overlays opened from the profile header (iOS presents these as sheets).
    val wishlistViewModel: WishlistViewModel = viewModel()
    var showWishlist by remember { mutableStateOf(false) }
    var showFullList by remember { mutableStateOf(false) }
    var wishlistDetail by remember { mutableStateOf<WishlistItem?>(null) }

    // Community tab + its read-only bar detail overlay.
    val communityViewModel: CommunityViewModel = viewModel()
    val communityState by communityViewModel.state.collectAsState()
    var communityDetail by remember { mutableStateOf<DBCommunityEntry?>(null) }

    // Settings + Notifications overlays (opened from the profile header chrome).
    var showSettings by remember { mutableStateOf(false) }
    var showNotifications by remember { mutableStateOf(false) }
    var showProUpgrade by remember { mutableStateOf(false) }
    var showModeration by remember { mutableStateOf(false) }

    Box(
        Modifier
            .fillMaxSize()
            .background(Temper.colors.pageBg),
    ) {
        // Tab bodies live in their own Box so the visible tab's zIndex (it draws +
        // hit-tests on top) can't disturb the overlay/tab-bar stacking in the outer
        // Box, which still relies on declaration order.
        Box(Modifier.fillMaxSize()) {
            TabSlot(visible = selectedTab == 0) {
                HomeScreen(
                    onOpenSettings = { showSettings = true },
                    onOpenBar = { detailBar = it },
                    onOpenWishlist = { wishlistViewModel.load(); showWishlist = true },
                    onOpenFullList = { showFullList = true },
                    onOpenNotifications = { showNotifications = true },
                    viewModel = homeViewModel,
                )
            }
            TabSlot(visible = selectedTab == 1) {
                DiscoverScreen()
            }
            TabSlot(visible = selectedTab == 2) {
                CommunityScreen(
                    onOpenEntry = { communityDetail = it },
                    onOpenOwnBar = { communityDetail = it },
                    viewModel = communityViewModel,
                )
            }
        }

        // Bar detail overlay. Drawn after the tab bodies and the FAB but before the
        // tab bar, so it covers the Profile content + FAB while the custom tab bar
        // stays on top — matching iOS, where the pushed BarDetailView hides the FAB
        // but the tab bar remains. The system back gesture dismisses it first.
        BackHandler(enabled = detailVisible) { detailBar = null }
        if (detailVisible) {
            BarDetailScreen(
                bar = detailBar!!,
                onBack = { detailBar = null },
                onEdit = { detailBar?.let { addBarRequest = AddBarRequest(editingBar = it) } },
                onDelete = {
                    detailBar?.let { homeViewModel.deleteBar(it) }
                    detailBar = null
                },
                modifier = Modifier.absorbPointerInput(),
            )
        }

        // FAB only on the Profile tab, exactly like iOS (it lives inside the My Bars
        // NavigationStack). The Flight option follows the `bulk_upload` feature flag
        // (resolved in MainViewModel), matching iOS's `isFeatureAvailable` check — not
        // a Pro gate, since that flag is `requires_paid = false`. Hidden while the
        // detail overlay is up, matching the pushed-detail view in iOS.
        if (selectedTab == 0 && detailBar == null) {
            ExpandingFab(
                expanded = fabExpanded,
                onToggle = { fabExpanded = !fabExpanded },
                onCollapse = { fabExpanded = false },
                bulkUploadAvailable = bulkUploadAvailable,
                onLogTried = {
                    fabExpanded = false
                    addBarRequest = AddBarRequest(initialList = AddBarInitialList.TRIED)
                },
                onAddWishlist = {
                    fabExpanded = false
                    addBarRequest = AddBarRequest(initialList = AddBarInitialList.WISHLIST)
                },
                onLogFlight = { fabExpanded = false /* BulkUpload sheet — slice 4h */ },
            )
        }

        CustomTabBar(
            selected = selectedTab,
            onSelect = { selectedTab = it; fabExpanded = false },
            modifier = Modifier.align(Alignment.BottomCenter),
        )

        // Full "Tried" list (over the user's already-loaded bars).
        if (showFullList) {
            BackHandler(enabled = true) { showFullList = false }
            FullListScreen(
                bars = homeState.bars,
                onBack = { showFullList = false },
                onOpenBar = { showFullList = false; detailBar = it },
                modifier = Modifier.absorbPointerInput(),
            )
        }

        // Wishlist list + its detail.
        if (showWishlist) {
            BackHandler(enabled = true) { showWishlist = false }
            WishlistScreen(
                viewModel = wishlistViewModel,
                onBack = { showWishlist = false },
                onOpenDetail = { wishlistDetail = it },
                modifier = Modifier.absorbPointerInput(),
            )
        }
        wishlistDetail?.let { item ->
            BackHandler(enabled = true) { wishlistDetail = null }
            WishlistDetailScreen(
                item = item,
                onBack = { wishlistDetail = null },
                onEdit = { addBarRequest = AddBarRequest(editingWishlist = item) },
                onMarkTried = { addBarRequest = AddBarRequest(editingWishlist = item, startAsTried = true) },
                onDelete = {
                    wishlistViewModel.delete(item)
                    homeViewModel.adjustWishlistCount(-1)
                    wishlistDetail = null
                },
                modifier = Modifier.absorbPointerInput(),
            )
        }

        // Community bar detail (read-only) over the Community tab.
        communityDetail?.let { entry ->
            BackHandler(enabled = true) { communityDetail = null }
            CommunityBarDetailScreen(
                entry = entry,
                saved = Recommender.key(entry.brand, entry.name) in communityState.savedKeys,
                onBack = { communityDetail = null },
                onToggleSave = { communityViewModel.toggleWishlist(entry) },
                modifier = Modifier.absorbPointerInput(),
            )
        }

        // Settings + Notifications, opened from the profile header gear/bell.
        if (showSettings) {
            BackHandler(enabled = true) { showSettings = false }
            SettingsScreen(
                profile = homeState.profile,
                onBack = { showSettings = false },
                onSignOut = onSignOut,
                onUpgrade = { showProUpgrade = true },
                onOpenModeration = { showModeration = true },
                modifier = Modifier.absorbPointerInput(),
            )
        }
        if (showModeration) {
            BackHandler(enabled = true) { showModeration = false }
            ModerationScreen(onBack = { showModeration = false }, modifier = Modifier.absorbPointerInput())
        }
        if (showNotifications) {
            BackHandler(enabled = true) { showNotifications = false }
            NotificationsScreen(
                username = homeState.profile.username,
                onBack = { showNotifications = false },
                modifier = Modifier.absorbPointerInput(),
            )
        }

        // Add/Edit modal — drawn last so it covers the tabs + tab bar, like the iOS
        // sheet. Its save runs on the home VM's scope (survives dismissal); the
        // screen calls onSubmit then onClose. After an edit launched from the detail
        // screen, refresh the visible detail to the just-saved bar; after a
        // wishlist-affecting save, refresh the wishlist list and close its detail.
        addBarRequest?.let { request ->
            BackHandler(enabled = true) { addBarRequest = null }
            AddBarScreen(
                request = request,
                existingBars = homeState.bars,
                onClose = { addBarRequest = null },
                onRequirePro = { showProUpgrade = true },
                onSubmit = { result ->
                    homeViewModel.persist(result)
                    when (result) {
                        is AddBarResult.TriedEdit -> detailBar = result.bar
                        is AddBarResult.WishlistNew,
                        is AddBarResult.WishlistEdit,
                        is AddBarResult.Promote -> {
                            wishlistViewModel.load()
                            wishlistDetail = null
                        }
                        else -> {}
                    }
                },
                modifier = Modifier.absorbPointerInput(),
            )
        }

        // Temper Pro paywall — topmost so it can layer over the Add/Edit screen when
        // the AI-identify gate is hit. The purchase itself wires up in Step 5.
        if (showProUpgrade) {
            BackHandler(enabled = true) { showProUpgrade = false }
            ProUpgradeScreen(onClose = { showProUpgrade = false })
        }
    }
}

// ── Cross-faded tab bodies ───────────────────────────────────────────────────

/**
 * One tab body. Kept composed regardless of visibility (so its state survives a
 * tab switch, like iOS's stacked NavigationStacks) but drawn transparent and
 * input-blocked when not selected.
 */
@Composable
private fun TabSlot(visible: Boolean, content: @Composable () -> Unit) {
    // The visible tab is lifted above the hidden (alpha-0) ones via zIndex, so it —
    // not whichever hidden tab happens to be declared last — receives scrolls and
    // taps. The hidden tabs stay composed (state survives a switch, like iOS's
    // stacked NavigationStacks) but sit underneath the opaque visible tab, so they
    // can't intercept input. Previously a hidden tab consumed every pointer event on
    // the Initial pass, which swallowed the visible tab's scrolls and button taps.
    Box(
        Modifier
            .fillMaxSize()
            .zIndex(if (visible) 1f else 0f)
            .graphicsLayer { alpha = if (visible) 1f else 0f },
    ) {
        content()
    }
}

// ── Custom tab bar ───────────────────────────────────────────────────────────

/**
 * Full-width 3-way tab bar (each third is a 33%-of-screen tap target), ported from
 * iOS `customTabBar`. A 0.5pt hairline tops it; the gesture-nav inset below is
 * filled with `pageBg` so the bar reaches the screen edge.
 */
@Composable
private fun CustomTabBar(selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().background(Temper.colors.pageBg)) {
        Box(Modifier.fillMaxWidth().height(0.5.dp).background(Temper.colors.border))
        Row(Modifier.fillMaxWidth().height(56.dp)) {
            TabButton("Profile", Icons.Filled.AccountCircle, 0, selected, onSelect, Modifier.weight(1f))
            TabButton("Discover", Icons.Filled.AutoAwesome, 1, selected, onSelect, Modifier.weight(1f))
            TabButton("Community", Icons.Filled.Public, 2, selected, onSelect, Modifier.weight(1f))
        }
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
    }
}

@Composable
private fun TabButton(
    label: String,
    icon: ImageVector,
    index: Int,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val active = selected == index
    // iOS: selected = TC.green, unselected = TC.earth.opacity(0.55).
    val tint = if (active) Temper.colors.green else Temper.colors.earth.copy(alpha = 0.55f)
    Column(
        modifier
            .fillMaxHeight()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null, // iOS `.buttonStyle(.plain)` — no ripple.
                onClick = { onSelect(index) },
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(3.dp))
        Text(label, style = Temper.type.tabLabel, color = tint)
    }
}

// ── Expanding FAB ────────────────────────────────────────────────────────────

/**
 * The orange "+" speed-dial, ported from iOS `fabButton`. Tapping toggles three
 * action bubbles above a tap-to-dismiss scrim; the "+" rotates 45° when open.
 *
 * iOS fans the bubbles out at hand-tuned offsets; we stack them vertically above
 * the FAB (a standard Android speed-dial), which reads the same. The Flight option
 * is gated on [bulkUploadAvailable], mirroring iOS's `bulk_upload` feature check.
 */
@Composable
private fun ExpandingFab(
    expanded: Boolean,
    onToggle: () -> Unit,
    onCollapse: () -> Unit,
    bulkUploadAvailable: Boolean,
    onLogTried: () -> Unit,
    onAddWishlist: () -> Unit,
    onLogFlight: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        // Tap-to-dismiss scrim. iOS uses an ultraThinMaterial blur at 0.5 opacity;
        // we approximate with a subtle dim (true blur is API 31+ and costly).
        if (expanded) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.18f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onCollapse,
                    ),
            )
        }

        Column(
            Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 22.dp, bottom = 84.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            AnimatedVisibility(visible = expanded) {
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    // Highest bubble first; the Pro-gated Flight option sits nearest
                    // the FAB, matching iOS's stacking order (Wishlist, Tried, Flight).
                    FabSubBubble("Add to Wishlist", Icons.Filled.Bookmark, Temper.colors.orange, onAddWishlist)
                    FabSubBubble("Log a Tried Bar", Icons.Filled.CheckCircle, Temper.colors.green, onLogTried)
                    if (bulkUploadAvailable) {
                        FabSubBubble("Log a Tasting Flight", Icons.Filled.Layers, Temper.colors.orangeDark, onLogFlight)
                    }
                }
            }
            FabButton(expanded, onToggle)
        }
    }
}

@Composable
private fun FabButton(expanded: Boolean, onToggle: () -> Unit) {
    val rotation by animateFloatAsState(if (expanded) 45f else 0f, label = "fabRotation")
    Box(
        Modifier
            .size(64.dp)
            .shadow(8.dp, CircleShape)
            .background(Temper.colors.orange, CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onToggle,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Filled.Add,
            contentDescription = "Add",
            tint = Color.White,
            modifier = Modifier
                .size(28.dp)
                .graphicsLayer { rotationZ = rotation },
        )
    }
}

@Composable
private fun FabSubBubble(label: String, icon: ImageVector, circleColor: Color, onClick: () -> Unit) {
    Row(
        modifier = Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onClick,
        ),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = Temper.type.bodySemibold,
            color = Temper.colors.brown,
            modifier = Modifier
                .shadow(4.dp, CircleShape)
                .background(Temper.colors.card, CircleShape)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        )
        Box(
            Modifier
                .size(48.dp)
                .shadow(5.dp, CircleShape)
                .background(circleColor, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
        }
    }
}

// ── Placeholder tab bodies (replaced by real screens in later Step-4 slices) ──

@Composable
private fun TabPlaceholder(title: String, subtitle: String) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(Temper.dimens.screenPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, style = Temper.type.screenTitle, color = Temper.colors.brown)
        Spacer(Modifier.height(8.dp))
        Text(
            subtitle,
            style = Temper.type.body,
            color = Temper.colors.earth,
            textAlign = TextAlign.Center,
        )
    }
}
