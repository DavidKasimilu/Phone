package com.example.ui.components

import androidx.compose.ui.graphics.graphicsLayer
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material3.Badge
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import coil.compose.SubcomposeAsyncImage
import coil.decode.SvgDecoder
import coil.request.ImageRequest
import com.example.data.models.ClonedAppInstance
import com.example.ui.screens.CloneAppVisualIcon
import com.example.ui.screens.resolveCloneCleanLabel
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.material3.MaterialTheme
import coil.request.SuccessResult
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.Image
import androidx.compose.material.icons.filled.Add

// ---------------------------------------------------------------------------------------------
// Model
// ---------------------------------------------------------------------------------------------

/** One tile in the app drawer. [icon] receives the size the tile wants the icon drawn at. */
data class DrawerEntry(
    val key: String,
    val label: String,
    val badge: Int = 0,
    val icon: @Composable (Dp) -> Unit,
    /** Long-press menu (Edit / Close / Delete for a cloned app). Empty = no menu. */
    val menu: List<DrawerMenuItem> = emptyList(),
    /** True while the app is open in the background: the tile gets a small dot. */
    val running: Boolean = false,
    /** Double tap on the tile, when it does something other than a single tap. */
    val onDoubleClick: (() -> Unit)? = null,
    /** Kept last so callers can pass it as a trailing lambda. */
    val onClick: () -> Unit
)

data class DrawerMenuItem(
    val label: String,
    val destructive: Boolean = false,
    val onClick: () -> Unit
)

data class DrawerSection(val title: String?, val entries: List<DrawerEntry>)

// ---------------------------------------------------------------------------------------------
// Floating round button (draggable, snaps to the nearest screen edge, remembers where it was)
// ---------------------------------------------------------------------------------------------

private const val FAB_PREFS = "xeno_app_drawer_fab"

@Composable
fun AppDrawerFab(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences(FAB_PREFS, Context.MODE_PRIVATE) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.systemBars)
    ) {
        val fabSizePx = with(density) { 56.dp.toPx() }
        val marginPx = with(density) { 10.dp.toPx() }
        val maxX = (constraints.maxWidth - fabSizePx - marginPx).coerceAtLeast(marginPx)
        val maxY = (constraints.maxHeight - fabSizePx - marginPx).coerceAtLeast(marginPx)

        val startOnLeft = remember { prefs.getBoolean("left", false) }
        val startYFraction = remember { prefs.getFloat("y_frac", 0.62f) }

        val animX = remember { Animatable(if (startOnLeft) marginPx else maxX) }
        var y by remember { mutableFloatStateOf((maxY * startYFraction).coerceIn(marginPx, maxY)) }
        var dragging by remember { mutableStateOf(false) }

        // Keep the button on screen after rotation / window resize
        LaunchedEffect(maxX, maxY) {
            y = y.coerceIn(marginPx, maxY)
            animX.snapTo(animX.value.coerceIn(marginPx, maxX))
        }

        val fabPress = remember { MutableInteractionSource() }
        Box(
            modifier = Modifier
                .offset { IntOffset(animX.value.roundToInt(), y.roundToInt()) }
                .size(56.dp)
                .pressScale(fabPress, 0.88f)
                .alpha(if (dragging) 1f else 0.92f)
                .shadow(8.dp, CircleShape)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .pointerInput(maxX, maxY) {
                    detectDragGestures(
                        onDragStart = { dragging = true },
                        onDragEnd = {
                            dragging = false
                            val toLeft = animX.value < maxX / 2f
                            scope.launch { animX.animateTo(if (toLeft) marginPx else maxX, tween(180)) }
                            prefs.edit()
                                .putBoolean("left", toLeft)
                                .putFloat("y_frac", if (maxY > 0f) (y / maxY).coerceIn(0f, 1f) else 0.62f)
                                .apply()
                        },
                        onDragCancel = { dragging = false },
                        onDrag = { change, drag ->
                            change.consume()
                            y = (y + drag.y).coerceIn(marginPx, maxY)
                            scope.launch { animX.snapTo((animX.value + drag.x).coerceIn(marginPx, maxX)) }
                        }
                    )
                }
                .clickable(
                    interactionSource = fabPress,
                    indication = null,
                    onClick = onClick
                )
                .testTag("app_drawer_fab"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.Apps,
                contentDescription = "Open app drawer",
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Square, scrollable drawer modal
// ---------------------------------------------------------------------------------------------

@Composable
fun AppDrawerModal(
    visible: Boolean,
    sections: List<DrawerSection>,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(enabled = visible) { onDismiss() }

    Box(modifier = modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(140)),
            exit = fadeOut(tween(120))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.6f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
            )
        }

        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(150)) + scaleIn(
                initialScale = 0.88f,
                animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.72f, stiffness = 380f)
            ),
            exit = fadeOut(tween(110)) + scaleOut(targetScale = 0.9f, animationSpec = tween(110)),
            modifier = Modifier.align(Alignment.Center)
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.systemBars)
                    .padding(20.dp),
                contentAlignment = Alignment.Center
            ) {
                // Perfect square: the shorter screen side minus margins, capped for tablets
                val side = (if (maxWidth < maxHeight) maxWidth else maxHeight).coerceAtMost(420.dp)
                Column(
                    modifier = Modifier
                        .size(side)
                        .shadow(18.dp, RoundedCornerShape(26.dp))
                        .clip(RoundedCornerShape(26.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        // Swallow taps inside the card so they don't dismiss the scrim
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                        .testTag("app_drawer_modal")
                ) {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(4),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        sections.forEach { section ->
                            if (!section.title.isNullOrBlank()) {
                                item(
                                    key = "title_${section.title}",
                                    span = { GridItemSpan(maxLineSpan) }
                                ) {
                                    Text(
                                        text = section.title,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.labelLarge,
                                        modifier = Modifier.padding(start = 6.dp, top = 6.dp, bottom = 2.dp)
                                    )
                                }
                            }
                            items(section.entries, key = { "${section.title}_${it.key}" }) { entry ->
                                DrawerTile(
                                    entry = entry,
                                    index = section.entries.indexOf(entry),
                                    onDismiss = onDismiss
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerTile(entry: DrawerEntry, index: Int, onDismiss: () -> Unit) {
    // Tiles settle in one after another when the drawer opens
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay((index.coerceAtMost(12) * 14L))
        shown = true
    }
    val appear by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(180),
        label = "tile_appear"
    )
    val press = remember { MutableInteractionSource() }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = appear
                translationY = (1f - appear) * 14f
            }
            .pressScale(press)
            .clip(RoundedCornerShape(16.dp))
            .clickable(interactionSource = press, indication = androidx.compose.foundation.LocalIndication.current) {
                onDismiss()
                entry.onClick()
            }
            .padding(vertical = 8.dp, horizontal = 2.dp)
            .testTag("drawer_tile_${entry.key}")
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            entry.icon(50.dp)
            if (entry.badge > 0) {
                Badge(modifier = Modifier.offset(x = 6.dp, y = (-4).dp)) {
                    Text(if (entry.badge > 99) "99+" else entry.badge.toString(), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Text(
            text = entry.label,
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp)
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Brand icons: real logos from the Simple Icons CDN (SVG), drawn white on the brand colour.
// While loading, or when offline / the CDN has no logo, the existing built-in icon is shown.
// ---------------------------------------------------------------------------------------------

private enum class Brand(
    val slug: String,
    val keywords: List<String>,
    val colors: List<Color>,
    val glyphHex: String = "FFFFFF"
) {
    MESSENGER("messenger", listOf("messenger", "com.facebook.orca"), listOf(Color(0xFF00B2FF), Color(0xFF006AFF))),
    INSTAGRAM(
        "instagram", listOf("instagram"),
        listOf(Color(0xFF833AB4), Color(0xFFE1306C), Color(0xFFF77737), Color(0xFFFCAF45))
    ),
    WHATSAPP("whatsapp", listOf("whatsapp"), listOf(Color(0xFF25D366), Color(0xFF128C7E))),
    FACEBOOK("facebook", listOf("facebook"), listOf(Color(0xFF1877F2), Color(0xFF0C5DC7))),
    YOUTUBE("youtube", listOf("youtube", "youtu.be"), listOf(Color(0xFFFF0000), Color(0xFFCC0000))),
    GMAIL("gmail", listOf("gmail", "com.google.android.gm", "mail.google.com"), listOf(Color(0xFFEA4335), Color(0xFFC5221F))),
    DISCORD("discord", listOf("discord"), listOf(Color(0xFF5865F2), Color(0xFF4752C4))),
    TIKTOK("tiktok", listOf("tiktok"), listOf(Color(0xFF111111), Color(0xFF000000))),
    TELEGRAM("telegram", listOf("telegram"), listOf(Color(0xFF2AABEE), Color(0xFF229ED9))),
    SNAPCHAT("snapchat", listOf("snapchat"), listOf(Color(0xFFFFFC00), Color(0xFFFFE600)), glyphHex = "000000"),
    SPOTIFY("spotify", listOf("spotify"), listOf(Color(0xFF1ED760), Color(0xFF1DB954))),
    NETFLIX("netflix", listOf("netflix"), listOf(Color(0xFFE50914), Color(0xFFB20710))),
    REDDIT("reddit", listOf("reddit"), listOf(Color(0xFFFF4500), Color(0xFFD93A00))),
    PINTEREST("pinterest", listOf("pinterest"), listOf(Color(0xFFE60023), Color(0xFFBD081C))),
    TWITTER("x", listOf("twitter", "//x.com", "com.twitter"), listOf(Color(0xFF111111), Color(0xFF000000)))
}

private fun detectBrand(instance: ClonedAppInstance): Brand? {
    val hay = buildString {
        append(instance.packageName).append(' ')
        append(instance.originalName).append(' ')
        append(instance.displayName).append(' ')
        append(instance.targetUrl)
    }.lowercase()
    return Brand.values().firstOrNull { b -> b.keywords.any { hay.contains(it) } }
}

private object BrandImageLoader {
    @Volatile private var loader: ImageLoader? = null

    fun get(context: Context): ImageLoader {
        loader?.let { return it }
        return synchronized(this) {
            loader ?: ImageLoader.Builder(context.applicationContext)
                .components { add(SvgDecoder.Factory()) }
                .build()
                .also { loader = it }
        }
    }
}

private fun brandIconRequest(context: Context, url: String): ImageRequest =
    ImageRequest.Builder(context)
        .data(url)
        .memoryCacheKey(url)
        .diskCacheKey(url)
        .crossfade(false) // a fade on every open is what made the icons "flash"
        .build()

/** Decoded brand logos, kept for the life of the app so a tile never has to "load" twice. */
private object BrandBitmapCache {
    private val map = java.util.concurrent.ConcurrentHashMap<String, ImageBitmap>()
    fun get(url: String): ImageBitmap? = map[url]
    fun put(url: String, bitmap: ImageBitmap) { map[url] = bitmap }
}

private suspend fun loadBrandBitmap(context: Context, url: String): ImageBitmap? {
    BrandBitmapCache.get(url)?.let { return it }
    val result = BrandImageLoader.get(context).execute(brandIconRequest(context, url))
    val drawable = (result as? SuccessResult)?.drawable ?: return null
    val bitmap = drawable.toBitmap(256, 256).asImageBitmap()
    BrandBitmapCache.put(url, bitmap)
    return bitmap
}

/**
 * Decode every brand logo once, up front. After this the launcher draws every logo in its very first
 * frame, with no loading state at all. Call from a LaunchedEffect when the list of clones changes.
 */
suspend fun preloadBrandIcons(context: Context, instances: List<ClonedAppInstance>) {
    instances.mapNotNull { detectBrand(it) }.distinct().forEach { brand ->
        loadBrandBitmap(context, "https://cdn.simpleicons.org/${brand.slug}/${brand.glyphHex}")
    }
}

/** Icon for one cloned app. Draws from the cache when it can, so it never flashes or changes. */
@Composable
fun BrandAppIcon(instance: ClonedAppInstance, size: Dp) {
    val brand = remember(instance) { detectBrand(instance) }
    val fallback: @Composable () -> Unit = {
        CloneAppVisualIcon(instance = instance, iconSize = size - 4.dp, cornerRadius = size * 0.28f)
    }
    if (brand == null) {
        fallback()
        return
    }

    val context = LocalContext.current
    val url = remember(brand) { "https://cdn.simpleicons.org/${brand.slug}/${brand.glyphHex}" }
    // Already decoded: the logo is part of the first frame, nothing loads and nothing pops in
    val cached = BrandBitmapCache.get(url)
    var bitmap by remember(url) { mutableStateOf(cached) }
    var failed by remember(url) { mutableStateOf(false) }
    val appear = remember(url) { Animatable(if (cached != null) 1f else 0f) }

    LaunchedEffect(url) {
        if (bitmap == null) {
            val loaded = loadBrandBitmap(context, url)
            if (loaded != null) {
                bitmap = loaded
                appear.animateTo(1f, tween(160)) // only ever happens the first time on a fresh install
            } else {
                failed = true
            }
        }
    }

    Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
        if (failed) {
            fallback()
        } else {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(size * 0.28f))
                    .background(
                        if (brand.colors.size > 1) Brush.linearGradient(brand.colors)
                        else Brush.linearGradient(listOf(brand.colors[0], brand.colors[0]))
                    )
            )
            bitmap?.let { logo ->
                Image(
                    bitmap = logo,
                    contentDescription = resolveCloneCleanLabel(instance),
                    modifier = Modifier
                        .matchParentSize()
                        .padding(size * 0.24f)
                        .alpha(appear.value)
                )
            }
        }
    }
}

/** The "+" tile: same size and shape as an app icon, neutral so it never competes with them. */
@Composable
fun PlusAppIcon(size: Dp) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.28f))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        Icon(
            imageVector = Icons.Filled.Add,
            contentDescription = "Add app",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(size * 0.45f)
        )
    }
}

/** Plain coloured tile with a Material glyph, for built-in apps (Browser, Files, Gallery, ...). */
@Composable
fun GlyphAppIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    top: Color,
    bottom: Color,
    size: Dp,
    description: String
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.28f))
            .background(Brush.verticalGradient(listOf(top, bottom)))
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = Color.White,
            modifier = Modifier.size(size * 0.5f)
        )
    }
}
