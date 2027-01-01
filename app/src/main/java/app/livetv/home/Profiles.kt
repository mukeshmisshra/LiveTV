package app.livetv.home

import android.content.ActivityNotFoundException
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Paint
import android.media.ThumbnailUtils
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Scale
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * One person at home. [face] is an emoji, or the name of a file with their photo. [place] is where Store keeps what is theirs:
 * the first profile has "", so it goes on with everything that was there before there were profiles.
 */
data class Profile(val id: Int, val name: String, val face: String, val color: Int, val place: String) {
    fun line() = listOf(id, color, place, face, name).joinToString("\n")

    companion object {
        const val MOST = 5
        const val LONGEST = 20
        fun of(line: String) = line.split("\n", limit = 5).let { Profile(it[0].toInt(), it[4], it[3], it[1].toInt(), it[2]) }

        /** With a number and a colour that none of the [others] has. */
        fun new(others: List<Profile>, name: String, face: String): Profile {
            val id = generateSequence { (1000..9999).random() }.first { new -> others.none { it.id == new } }
            return Profile(id, tidy(name), face, freeColor(others), if (others.isEmpty()) "" else "@$id")
        }
        fun freeColor(others: List<Profile>) = (0 until MOST).first { color -> others.none { it.color == color } }
        fun tidy(name: String) = name.trim().replace(Regex("\\s+"), " ").take(LONGEST).trim()
    }
}

/** The people who share this phone or television. They are kept on it only: there is no account behind them. */
object Profiles {
    private var lines by Names("profiles")
    private var on by Option("profile", 0)
    val all get() = lines.map(Profile::of)
    /** Nobody until the first profile is made. */
    val now get() = all.let { all -> all.find { it.id == on } ?: all.firstOrNull() }

    init { Store.turnTo(now?.place ?: ""); forgetPhotos() }

    fun turnTo(p: Profile) {
        if (p.id == on) return
        PlayerActivity.close() // first, so that what was watched in the small window counts for the one who watched it
        on = p.id
        Store.turnTo(p.place)
        Repo.scope.launch { Repo.show() }
    }

    fun add(name: String, face: String) {
        if (all.size >= Profile.MOST) return
        val (language, letters) = Options.language to Options.textSize
        val p = Profile.new(all, name, face)
        lines += p.line()
        turnTo(p)
        // Whoever makes it can read this screen; the person it is for changes both later.
        Options.language = language; Options.textSize = letters
        forgetPhotos()
    }

    fun change(p: Profile, name: String, face: String) {
        lines = all.map { (if (it.id == p.id) it.copy(name = Profile.tidy(name), face = face) else it).line() }
        forgetPhotos()
    }

    /** The last one has to stay. */
    fun remove(p: Profile) {
        turnTo(all.firstOrNull { it.id != p.id } ?: return)
        lines = all.filter { it.id != p.id }.map { it.line() }
        Store.wipe(p.place)
        forgetPhotos()
    }

    /** A small square copy of the photo at [from] in the app's own folder, or null when it is none. The copy has nothing of what cameras write into a photo, such as the place. */
    suspend fun photo(context: Context, from: Uri): String? = withContext(Dispatchers.IO) {
        val request = ImageRequest.Builder(context).data(from).size(SIDE).scale(Scale.FILL).allowHardware(false).memoryCachePolicy(CachePolicy.DISABLED).build()
        val image = context.imageLoader.execute(request).drawable ?: return@withContext null
        runCatching {
            val name = "face-${System.currentTimeMillis()}$PHOTO"
            File(Store.folder, name).outputStream().use { check(ThumbnailUtils.extractThumbnail(image.toBitmap(), SIDE, SIDE).compress(Bitmap.CompressFormat.JPEG, 90, it)) }
            name
        }.getOrNull()
    }

    /** Photos that no profile has any more, or that were chosen and not saved. */
    private fun forgetPhotos() {
        val used = all.map { it.face }
        Store.folder.listFiles { file -> file.name.startsWith("face-") && file.name !in used }?.forEach { it.delete() }
    }

    private const val SIDE = 400
    const val PHOTO = ".jpg"
}

private val COLORS = listOf(Color(0xFF0C8599), Color(0xFF1E9E4A), Color(0xFFE8590C), Color(0xFFD6336C), Color(0xFF7048E8))

/** Older phones have no picture for some of them. */
private val EMOJIS = listOf(
    "😀", "😎", "🤓", "👩", "👨", "👵", "👴", "👧", "👦", "👳", "🙏", "🌸", "🌻", "🌳", "🦁", "🐯", "🐘", "🦚", "🐬", "🐱", "🏏", "⚽", "🎵", "🎬", "📚", "☕", "🥭", "🚗", "🚜", "⭐",
).filter { Paint().hasGlyph(it) }

/** The picture of a profile on its colour. */
@Composable
fun Face(face: String, color: Int, size: Dp) = Box(Modifier.size(size).clip(CircleShape).background(COLORS[color]), Alignment.Center) {
    if (face.endsWith(Profiles.PHOTO)) AsyncImage(File(Store.folder, face), null, Modifier.fillMaxSize().padding(size * 0.05f).clip(CircleShape), error = rememberVectorPainter(Icons.Filled.Person), contentScale = ContentScale.Crop)
    // As large as the circle, whatever the letters are set to.
    else Text(face, fontSize = with(LocalDensity.current) { (size * 0.56f).toSp() })
}

/** Everybody side by side; the blue one is on. */
@Composable
fun Faces(start: Start?, tap: (Profile) -> Unit) {
    val inRow = if (TV) Profile.MOST else 3
    val gap = Arrangement.spacedBy(if (TV) 20.dp else 8.dp)
    val now = Profiles.now
    val place = remember { FocusRequester() }
    Column(Modifier.fillMaxWidth().enterAt(place, now != null).selectableGroup(), gap) {
        for (row in Profiles.all.chunked(inRow)) Row(Modifier.fillMaxWidth(), gap) {
            for (p in row) {
                val on = p == now
                Column(
                    Modifier.weight(1f).then(if (on) Modifier.focusRequester(place) else Modifier.edge(18.dp)).startHere(start.takeIf { on }).ring(18.dp).clip(RoundedCornerShape(18.dp)).background(if (on) Ink.picked else Ink.page)
                        .selectable(on, role = Role.RadioButton) { tap(p) }.padding(horizontal = 6.dp, vertical = 10.dp),
                    Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally,
                ) {
                    Face(p.face, p.color, 64.dp)
                    Text(p.name, color = if (on) Color.White else Ink.text, autoSize = TextAutoSize.StepBased(13.sp, 21.sp, 0.5.sp), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Words("ID ${p.id}", 15.sp, if (on) Color.White else Ink.soft, bold = false, lines = 1)
                }
            }
            repeat(inRow - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** The first thing in Settings. [from] is the button someone just came back from. */
@Composable
fun ProfilesCard(from: String?, start: Start, go: (String) -> Unit) {
    val all = Profiles.all
    Card(say("Profiles", "प्रोफ़ाइल", "प्रोफाइल"), say("Up to 5 people, each with their own channels, language and letter size", "5 लोगों तक, सबके अपने चैनल, भाषा और अक्षरों का आकार", "5 गोटे धरि, सभक अपन चैनल, भाषा आ अक्षरक आकार")) {
        if (all.isNotEmpty()) Faces(start.takeIf { from == null }) { Profiles.turnTo(it) }
        Row(horizontalArrangement = Arrangement.spacedBy(if (TV) 20.dp else 8.dp)) {
            if (all.isNotEmpty()) Small(say("Name and picture", "नाम और तस्वीर", "नाम आ तस्वीर"), Modifier.weight(1f).startHere(start.takeIf { from == "profile" })) { go("profile") }
            if (all.size < Profile.MOST) Small(say("New profile", "नई प्रोफ़ाइल", "नव प्रोफाइल"), Modifier.weight(1f).startHere(start.takeIf { from == "new" || from == null && all.isEmpty() })) { go("new") }
        }
    }
}

/** Opened from the small picture on the home screen. */
@Composable
fun WhoScreen(back: () -> Unit) = Column(Modifier.fillMaxSize()) {
    TopBar(say("Who is watching?", "कौन देख रहा है?", "के देखि रहल छथि?"), back)
    Box(Modifier.verticalScroll(rememberScrollState()).padding(start = LEFT, top = if (TV) 12.dp else 0.dp, end = RIGHT, bottom = TOP).background(Ink.card, RoundedCornerShape(18.dp)).padding(16.dp)) {
        Faces(remember { Start() }) { Profiles.turnTo(it); back() }
    }
}

/** Makes a profile, or changes [old]. */
@Composable
fun ProfileScreen(old: Profile?, back: () -> Unit) = Column(Modifier.fillMaxSize()) {
    TopBar(old?.name ?: say("New profile", "नई प्रोफ़ाइल", "नव प्रोफाइल"), back)
    var name by rememberSaveable { mutableStateOf(old?.name ?: "") }
    var face by rememberSaveable { mutableStateOf(old?.face ?: EMOJIS.first { new -> Profiles.all.none { it.face == new } }) }
    var missing by remember { mutableStateOf(false) }
    var broken by remember { mutableStateOf(false) }
    var sure by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()
    val keyboard = LocalSoftwareKeyboardController.current
    // Android's own window for photos: it gives the app the chosen one only, so no permission is needed. https://developer.android.com/training/data-storage/shared/photopicker
    val pick = rememberLauncherForActivityResult(PickVisualMedia()) { if (it != null) scope.launch { Profiles.photo(context, it).let { new -> broken = new == null; if (new != null) face = new } } }
    val color = old?.color ?: remember { Profile.freeColor(Profiles.all) }

    Announce(if (missing) say("Write a name", "नाम लिखें", "नाम लिखू") else if (broken) say("This photo does not open", "यह फ़ोटो नहीं खुल रही", "ई फोटो नहि खुजि रहल अछि") else null)
    Column(Modifier.weight(1f).verticalScroll(scroll).padding(start = LEFT, end = RIGHT, bottom = 12.dp), Arrangement.spacedBy(12.dp)) {
        Card(say("Name", "नाम", "नाम"), if (Profiles.all.isEmpty()) say("What you have so far goes into this profile", "अब तक का सब कुछ इसी प्रोफ़ाइल में रहेगा", "एखन धरिक सभ किछु एही प्रोफाइल मे रहत") else null) {
            Row(Modifier, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Face(face, color, 72.dp)
                OutlinedTextField(name, { name = it.take(Profile.LONGEST); missing = false }, Modifier.weight(1f).remoteLeaves(name.isEmpty()), singleLine = true, textStyle = TextStyle(fontSize = 23.sp, fontWeight = FontWeight.Bold, color = Ink.text),
                    placeholder = { Words(say("Write a name", "नाम लिखें", "नाम लिखू"), 21.sp, if (missing) Ink.red else Ink.soft, bold = missing, lines = 1) }, isError = missing, shape = RoundedCornerShape(18.dp),
                    keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words, autoCorrectEnabled = false, imeAction = ImeAction.Done), keyboardActions = KeyboardActions { keyboard?.hide() },
                    colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = Ink.soft, focusedBorderColor = Ink.chosen, errorBorderColor = Ink.red, cursorColor = Ink.text))
            }
            // With a remote, typing takes long.
            val names = listOf(say("Mother", "माँ", "माय"), say("Father", "पापा", "बाबू"), say("Grandma", "दादी", "दाइ"), say("Grandpa", "दादा", "बाबा"), say("Kids", "बच्चे", "बच्चा"))
            Choice(names.map { it to it }, name, Modifier.startHere(remember { Start() }), inRow = if (TV) 5 else 3) { name = it; missing = false; keyboard?.hide() }
        }
        Card(say("Picture", "तस्वीर", "तस्वीर")) {
            // A television has no photos of the family, and mostly nothing to choose one with.
            if (!TV) BigButton(say("Photo from the phone", "फ़ोन से फ़ोटो", "फोन सँ फोटो"), Ink.button) {
                keyboard?.hide()
                try { pick.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) } catch (e: ActivityNotFoundException) { broken = true }
            }
            if (broken) Words(say("This photo does not open", "यह फ़ोटो नहीं खुल रही", "ई फोटो नहि खुजि रहल अछि"), 19.sp, Ink.red)
            Column(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) {
                val inRow = if (TV) 10 else 6
                for (row in EMOJIS.chunked(inRow)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (it in row) Box(Modifier.weight(1f).ring(14.dp).clip(RoundedCornerShape(14.dp)).background(if (it == face) Ink.picked else Ink.page).then(if (it == face) Modifier else Modifier.edge(14.dp)).selectable(it == face, role = Role.RadioButton) { face = it; broken = false }.height(52.dp), Alignment.Center) {
                        Text(it, fontSize = with(LocalDensity.current) { 30.dp.toSp() })
                    }
                    repeat(inRow - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        if (old != null && Profiles.all.size > 1) Card(say("Remove this profile", "यह प्रोफ़ाइल हटाएँ", "ई प्रोफाइल हटाउ"), say("Its channels and what was watched are deleted too", "इसके चैनल और देखा हुआ भी मिट जाएगा", "एकर चैनल आ देखल सेहो मेटा जायत")) {
            BigButton(if (sure) say("Press again to remove", "हटाने के लिए फिर दबाएँ", "हटेबाक लेल फेर दबाउ") else say("Remove", "हटाएँ", "हटाउ"), Ink.page, Ink.red) { if (sure) { Profiles.remove(old); back() } else sure = true }
        }
    }
    // Always in sight, also above the keyboard.
    Box(Modifier.padding(start = LEFT, top = 4.dp, end = RIGHT, bottom = if (TV) TOP else 12.dp)) {
        BigButton(say("Save", "सेव करें", "सेव करू"), Ink.button) {
            if (name.isBlank()) { missing = true; scope.launch { scroll.animateScrollTo(0) } }
            else { if (old == null) Profiles.add(name, face) else Profiles.change(old, name, face); back() }
        }
    }
}
