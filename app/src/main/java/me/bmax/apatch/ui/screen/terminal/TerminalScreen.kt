package me.bmax.apatch.ui.screen.terminal

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.bmax.apatch.util.ShellMode
import me.bmax.apatch.util.ShellTerminalController
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester

private data class ExtraKeySpec(
    val label: String,
    val actionType: ExtraKeyAction
)

private enum class ExtraKeyAction {
    ESC,
    TAB,
    CTRL,
    ALT,
    LEFT,
    DOWN,
    UP,
    RIGHT,
    HOME,
    END,
    PGUP,
    PGDN,
    LITERAL_SLASH,
    LITERAL_DASH,
    LITERAL_TILDE,
    LITERAL_PIPE
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TerminalScreen(
    initialMode: ShellMode = ShellMode.NORMAL,
    onNavigateBack: () -> Unit
) {
    var selectedMode by remember { mutableStateOf(initialMode) }
    var terminalText by remember { mutableStateOf("") }
    var commandInput by remember { mutableStateOf("") }
    var ctrlActive by remember { mutableStateOf(false) }
    var altActive by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }

    val controller = remember {
        ShellTerminalController(
            onOutputUpdate = { updated -> terminalText = updated },
            onSessionExit = { _ -> }
        )
    }

    LaunchedEffect(selectedMode) {
        controller.start(selectedMode, rows = 30, cols = 88)
    }

    DisposableEffect(Unit) {
        onDispose {
            controller.stop()
        }
    }

    val lines = remember(terminalText) {
        if (terminalText.isEmpty()) emptyList() else terminalText.split("\n")
    }

    LaunchedEffect(lines.size) {
        if (lines.isNotEmpty()) {
            listState.scrollToItem(lines.lastIndex)
        }
    }

    fun submitCommand() {
        val toSend = commandInput
        commandInput = ""
        if (ctrlActive && toSend.isNotEmpty()) {
            controller.sendControlKey(toSend.first())
            ctrlActive = false
            return
        }
        val payload = if (altActive && toSend.isNotEmpty()) "\u001B$toSend" else toSend
        altActive = false
        controller.writeRaw("$payload\n")
    }

    fun handleInputChange(newValue: String) {
        if (ctrlActive && newValue.length > commandInput.length) {
            val addedChar = newValue.last()
            if (addedChar.isLetter()) {
                controller.sendControlKey(addedChar)
                ctrlActive = false
                commandInput = ""
                return
            }
        }
        if (altActive && newValue.length > commandInput.length) {
            val addedChar = newValue.last()
            controller.writeRaw("\u001B$addedChar")
            altActive = false
            commandInput = ""
            return
        }
        commandInput = newValue
    }

    fun handleExtraKey(action: ExtraKeyAction) {
        when (action) {
            ExtraKeyAction.ESC -> {
                ctrlActive = false
                altActive = false
                controller.writeRaw("\u001B")
            }
            ExtraKeyAction.TAB -> {
                controller.writeRaw("\t")
            }
            ExtraKeyAction.CTRL -> {
                ctrlActive = !ctrlActive
            }
            ExtraKeyAction.ALT -> {
                altActive = !altActive
            }
            ExtraKeyAction.LEFT -> controller.sendArrow("LEFT")
            ExtraKeyAction.DOWN -> controller.sendArrow("DOWN")
            ExtraKeyAction.UP -> controller.sendArrow("UP")
            ExtraKeyAction.RIGHT -> controller.sendArrow("RIGHT")
            ExtraKeyAction.HOME -> controller.sendArrow("HOME")
            ExtraKeyAction.END -> controller.sendArrow("END")
            ExtraKeyAction.PGUP -> controller.sendArrow("PGUP")
            ExtraKeyAction.PGDN -> controller.sendArrow("PGDN")
            ExtraKeyAction.LITERAL_SLASH -> controller.writeRaw("/")
            ExtraKeyAction.LITERAL_DASH -> controller.writeRaw("-")
            ExtraKeyAction.LITERAL_TILDE -> controller.writeRaw("~")
            ExtraKeyAction.LITERAL_PIPE -> controller.writeRaw("|")
        }
    }

    val topExtraRow = listOf(
        ExtraKeySpec("ESC", ExtraKeyAction.ESC),
        ExtraKeySpec("/", ExtraKeyAction.LITERAL_SLASH),
        ExtraKeySpec("-", ExtraKeyAction.LITERAL_DASH),
        ExtraKeySpec("HOME", ExtraKeyAction.HOME),
        ExtraKeySpec("▲", ExtraKeyAction.UP),
        ExtraKeySpec("END", ExtraKeyAction.END),
        ExtraKeySpec("PGUP", ExtraKeyAction.PGUP),
        ExtraKeySpec("~", ExtraKeyAction.LITERAL_TILDE)
    )

    val bottomExtraRow = listOf(
        ExtraKeySpec("TAB", ExtraKeyAction.TAB),
        ExtraKeySpec("CTRL", ExtraKeyAction.CTRL),
        ExtraKeySpec("ALT", ExtraKeyAction.ALT),
        ExtraKeySpec("◀", ExtraKeyAction.LEFT),
        ExtraKeySpec("▼", ExtraKeyAction.DOWN),
        ExtraKeySpec("▶", ExtraKeyAction.RIGHT),
        ExtraKeySpec("PGDN", ExtraKeyAction.PGDN),
        ExtraKeySpec("|", ExtraKeyAction.LITERAL_PIPE)
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.Terminal,
                            contentDescription = null
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Shell", style = MaterialTheme.typography.titleMedium)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { controller.clearOutput() }) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteSweep,
                            contentDescription = "Clear"
                        )
                    }
                    IconButton(onClick = { controller.start(selectedMode) }) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Restart session"
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(Color(0xFF0E1116))
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
        ) {
            // Mode Switcher: Normal Shell vs Root Shell
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF161B22))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ShellMode.entries.forEach { mode ->
                    FilterChip(
                        selected = selectedMode == mode,
                        onClick = { selectedMode = mode },
                        label = {
                            Text(
                                text = mode.label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        },
                        leadingIcon = if (mode == ShellMode.ROOT) {
                            {
                                Icon(
                                    imageVector = Icons.Outlined.Security,
                                    contentDescription = null
                                )
                            }
                        } else null
                    )
                }
            }

            // Terminal Output Area
            SelectionContainer(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    items(lines.size) { index ->
                        Text(
                            text = lines[index],
                            color = Color(0xFFE6EDF3),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.5.sp,
                            lineHeight = 16.sp,
                            softWrap = true
                        )
                    }
                }
            }

            // Command Input Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF161B22))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val promptPrefix = when {
                    ctrlActive -> "^"
                    altActive -> "M-"
                    selectedMode == ShellMode.ROOT -> "#"
                    else -> "$"
                }
                Text(
                    text = promptPrefix,
                    color = if (selectedMode == ShellMode.ROOT) Color(0xFFFF7B72) else Color(0xFF79C0FF),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(end = 6.dp)
                )
                BasicTextField(
                    value = commandInput,
                    onValueChange = ::handleInputChange,
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focusRequester)
                        .background(Color(0xFF0D1117), RoundedCornerShape(6.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    textStyle = TextStyle(
                        color = Color(0xFFE6EDF3),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp
                    ),
                    cursorBrush = SolidColor(Color(0xFF58A6FF)),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            submitCommand()
                        }
                    ),
                    decorationBox = { innerTextField ->
                        Box {
                            if (commandInput.isEmpty()) {
                                Text(
                                    text = if (ctrlActive) "Tap key for Ctrl+<key> (c, d, z...)" else "Type command...",
                                    color = Color(0xFF8B949E),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.5.sp
                                )
                            }
                            innerTextField()
                        }
                    }
                )
                Spacer(modifier = Modifier.width(6.dp))
                IconButton(
                    onClick = {
                        submitCommand()
                        focusRequester.requestFocus()
                    }
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send",
                        tint = Color(0xFF58A6FF)
                    )
                }
            }

            // Termux-like Extra Keys Row (Bottom)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF090C10))
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ExtraKeysSubRow(
                    keys = topExtraRow,
                    ctrlActive = false,
                    altActive = false,
                    onKeyClick = ::handleExtraKey
                )
                ExtraKeysSubRow(
                    keys = bottomExtraRow,
                    ctrlActive = ctrlActive,
                    altActive = altActive,
                    onKeyClick = ::handleExtraKey
                )
            }
        }
    }
}

@Composable
private fun ExtraKeysSubRow(
    keys: List<ExtraKeySpec>,
    ctrlActive: Boolean,
    altActive: Boolean,
    onKeyClick: (ExtraKeyAction) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        keys.forEach { key ->
            val isHighlighted = (key.actionType == ExtraKeyAction.CTRL && ctrlActive) ||
                (key.actionType == ExtraKeyAction.ALT && altActive)
            Surface(
                onClick = { onKeyClick(key.actionType) },
                shape = RoundedCornerShape(5.dp),
                color = if (isHighlighted) Color(0xFF1F6FEB) else Color(0xFF21262D),
                modifier = Modifier.height(34.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 11.dp)
                ) {
                    Text(
                        text = key.label,
                        color = if (isHighlighted) Color.White else Color(0xFFC9D1D9),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp,
                        fontWeight = if (isHighlighted) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }
    }
}
