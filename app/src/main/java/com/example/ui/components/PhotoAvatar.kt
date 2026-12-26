package com.example.ui.components

import android.content.Context
import android.net.Uri
import android.provider.ContactsContract
import android.util.Log
import androidx.compose.material3.Icon
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.models.ContactItem

/**
 * Finds the photo of a saved contact by name or phone number, so every avatar in the app
 * (calls, messages, keypad suggestions, call screens, contacts) shows the contact's picture
 * when the contact has one, and the colored initial otherwise.
 */
object ContactPhotoRegistry {
    // Read in composables so avatars refresh once the contacts finish loading
    val version = mutableIntStateOf(0)

    @Volatile
    private var byName: Map<String, String> = emptyMap()

    @Volatile
    private var byNumber: Map<String, String> = emptyMap()

    private fun tail(number: String): String {
        val digits = number.filter { it.isDigit() }
        return if (digits.length > 9) digits.takeLast(9) else digits
    }

    fun update(contacts: List<ContactItem>) {
        // An empty list means "not loaded", not "every photo was removed"
        if (contacts.isEmpty()) return
        val names = HashMap<String, String>()
        val numbers = HashMap<String, String>()
        for (c in contacts) {
            val photo = c.photoUri?.takeIf { it.isNotBlank() } ?: continue
            names[c.displayName.trim().lowercase()] = photo
            val all = if (c.allNumbers.isEmpty()) listOf(c.primaryNumber) else c.allNumbers
            for (n in all) {
                val t = tail(n)
                if (t.length >= 7) numbers[t] = photo
            }
        }
        byName = names
        byNumber = numbers
        version.intValue = version.intValue + 1
    }

    fun lookup(nameOrNumber: String): String? {
        val trimmed = nameOrNumber.trim()
        if (trimmed.isEmpty()) return null
        byName[trimmed.lowercase()]?.let { return it }
        val t = tail(trimmed)
        return if (t.length >= 7) byNumber[t] else null
    }

    // Photos Android itself has matched to a number, kept so a reload never blanks an avatar
    private val bySystem = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun knownFor(number: String): String? = bySystem[number]

    /** Asks Android's contacts directly, which handles country codes and spacing. Not on the main thread. */
    fun querySystem(context: Context, number: String): String? {
        return try {
            val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
            var photo: String? = null
            val cursor = context.contentResolver.query(
                uri, arrayOf(ContactsContract.PhoneLookup.PHOTO_THUMBNAIL_URI), null, null, null
            ) ?: return bySystem[number]
            cursor.use {
                while (photo == null && it.moveToNext()) photo = it.getString(0)
            }
            val result = photo
            if (result != null) bySystem[number] = result else bySystem.remove(number)
            result
        } catch (e: Exception) {
            Log.w("ContactPhoto", "lookup failed", e)
            bySystem[number]
        }
    }
}

/** Round avatar: contact photo when available, otherwise a colored circle with the initial. */
@Composable
fun PhotoAvatar(
    name: String,
    size: Dp,
    background: Color,
    modifier: Modifier = Modifier,
    letterColor: Color = Color.White,
    fontSize: TextUnit = (size.value * 0.5f).sp,
    letter: String? = null,
    photoUri: String? = null,
    phone: String? = null,
    placeholder: ImageVector? = null
) {
    val v = ContactPhotoRegistry.version.intValue
    val context = LocalContext.current.applicationContext
    // Short codes have digits and are looked up; named senders such as "MPESA" are not numbers
    val number = phone?.takeIf { p -> p.any { it.isDigit() } && p.none { it.isLetter() } }
    val fromList = remember(name, number, v) {
        number?.let { ContactPhotoRegistry.lookup(it) } ?: ContactPhotoRegistry.lookup(name)
    }
    val fromSystem by produceState(number?.let { ContactPhotoRegistry.knownFor(it) }, number, v) {
        value = number?.let { withContext(Dispatchers.IO) { ContactPhotoRegistry.querySystem(context, it) } }
    }
    val uri = photoUri ?: fromSystem ?: fromList
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(background),
        contentAlignment = Alignment.Center
    ) {
        if (placeholder != null) {
            Icon(placeholder, contentDescription = null, tint = letterColor, modifier = Modifier.size(size * 0.55f))
        } else {
            Text(
                text = letter ?: CallUi.avatarInitial(name),
                color = letterColor,
                fontWeight = FontWeight.Normal,
                fontSize = fontSize
            )
        }
        if (uri != null) {
            AsyncImage(
                model = uri,
                contentDescription = name,
                contentScale = ContentScale.Crop,
                onError = { Log.w("ContactPhoto", "photo not loaded: $uri", it.result.throwable) },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
