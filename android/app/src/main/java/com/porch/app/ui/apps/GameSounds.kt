package com.porch.app.ui.apps

import android.app.Activity
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.porch.app.R
import com.porch.app.ui.components.PorchIcons
import kotlinx.coroutines.delay

/** The games' sounds. Porch's own, made with android/tools/game_sounds.py. */
enum class GameSound(val file: Int) {
    Move(R.raw.game_move), Take(R.raw.game_take), Mark(R.raw.game_mark), Drop(R.raw.game_drop), Dice(R.raw.game_dice), Land(R.raw.game_land), Six(R.raw.game_six), Out(R.raw.game_out), Hop(R.raw.game_hop),
    Back(R.raw.game_back), Home(R.raw.game_home), Check(R.raw.game_check), Turn(R.raw.game_turn), Win(R.raw.game_win), Lose(R.raw.game_lose), Draw(R.raw.game_draw),
}

/**
 * Plays them while a game is open; they are loaded when the first game opens and let go when the last one closes.
 * Quiet when the switch in the game is off, and when the phone is on silent or vibrate.
 */
object GameSounds {
    private var pool: SoundPool? = null
    private var ids = emptyMap<GameSound, Int>()
    private var open = 0
    private var audio: AudioManager? = null
    private var prefs: android.content.SharedPreferences? = null
    var on by mutableStateOf(true)
        private set

    fun enter(context: Context) {
        if (open++ > 0) return
        val app = context.applicationContext
        prefs = app.getSharedPreferences("games", Context.MODE_PRIVATE)
        on = prefs?.getBoolean("sounds", true) ?: true
        audio = app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        // a phone without working sound still plays the game
        runCatching {
            val p = SoundPool.Builder().setMaxStreams(6).setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
            pool = p
            ids = GameSound.entries.associateWith { p.load(app, it.file, 1) }
        }
    }

    fun leave() {
        open = (open - 1).coerceAtLeast(0)
        if (open > 0) return
        runCatching { pool?.release() }
        pool = null; ids = emptyMap()
    }

    fun turn(to: Boolean) { on = to; prefs?.edit()?.putBoolean("sounds", to)?.apply(); if (to) play(GameSound.Mark) }

    /** [pitch]: 1 as it was made, up to 2 is higher. */
    fun play(sound: GameSound?, pitch: Float = 1f) {
        if (sound == null || !on) return
        val p = pool ?: return
        runCatching {
            if (audio?.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
            p.play(ids[sound] ?: return, 1f, 1f, 1, 0, pitch.coerceIn(0.5f, 2f))
        }
    }
}

/** Around a game's screen: gets the sounds ready, and makes the volume buttons change them. */
@Composable
fun WithGameSounds(content: @Composable () -> Unit) {
    val context = LocalContext.current
    DisposableEffect(Unit) {
        GameSounds.enter(context)
        val activity = context as? Activity
        val before = activity?.volumeControlStream
        activity?.volumeControlStream = AudioManager.STREAM_MUSIC
        onDispose { GameSounds.leave(); if (before != null) activity.volumeControlStream = before }
    }
    androidx.compose.foundation.layout.Box { content(); WinShower() }
}

/** The speaker in a game's top bar. */
@Composable
fun GameSoundButton() {
    IconButton(onClick = { GameSounds.turn(!GameSounds.on) }) {
        Icon(if (GameSounds.on) PorchIcons.Sound else PorchIcons.Mute, if (GameSounds.on) "Turn sounds off" else "Turn sounds on",
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** What a new board sounds like, for tic-tac-toe and four in a row. Null: nothing was put on it. */
internal fun boardSound(kind: String, before: String?, after: String): GameSound? = when {
    before == null || before.length != after.length || after.count { it != '.' } <= before.count { it != '.' } -> null
    kind == "four" -> GameSound.Drop
    else -> GameSound.Mark
}

/** What a chess move sounds like. Null for the board you see first. */
internal fun chessSound(before: Chess.Pos?, after: Chess.Pos): GameSound? = when {
    before == null || before.fen() == after.fen() -> null
    Chess.inCheck(after) && Chess.legal(after).isNotEmpty() -> GameSound.Check      // checkmate has the end's own sound
    after.board.count { it != '.' } < before.board.count { it != '.' } -> GameSound.Take
    else -> GameSound.Move
}

/** Every piece put on a board of tic-tac-toe or four in a row. */
@Composable
internal fun BoardSounds(kind: String, board: String) {
    var before by remember(kind) { mutableStateOf<String?>(null) }
    LaunchedEffect(kind, board) {
        val old = before; before = board
        val sound = boardSound(kind, old, board) ?: return@LaunchedEffect
        if (sound == GameSound.Drop) delay(fallMs((justPut(old, board) ?: 0) / 7).toLong())     // heard as it lands
        GameSounds.play(sound)
    }
}

/**
 * The end of a game, and "your turn" in a game with a friend. [over] is Win, Lose or Draw, null while it goes on.
 * Only what happens while you watch: opening a finished game is quiet.
 */
@Composable
internal fun GameEndSounds(over: GameSound?, myTurn: Boolean? = null, wait: Int = 350) {
    var going by remember { mutableStateOf(false) }
    LaunchedEffect(over) {
        if (over == null) going = true
        else if (going) { going = false; delay(wait.toLong()); GameSounds.play(over); if (over == GameSound.Win) GameShow.wins++ }
    }
    var waited by remember { mutableStateOf(false) }
    LaunchedEffect(myTurn, over) {
        if (over != null || myTurn == null) return@LaunchedEffect
        if (!myTurn) waited = true
        else if (waited) { waited = false; delay(450); GameSounds.play(GameSound.Turn) }
    }
}
