package me.bmax.apatch.ui.screen.terminal

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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
    val keyboardController = LocalSoftwareKeyboardController.current

    val controller = remember {
        ShellTerminalController(
            onOutputUpdate = { updated -> terminalText = updated },
            onSessionExit = { _ -> }
        )
    }

    LaunchedEffect(Unit) {
        runCatching {
            focusRequester.requestFocus()
            keyboardController?.show()
        }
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

    fun dispatchDirectInput(rawInput: String) {
        if (rawInput.isEmpty()) return
        for (ch in rawInput) {
            if (ctrlActive) {
                ctrlActive = false
                if (ch.isLetter()) {
                    controller.sendControlKey(ch)
                    continue
                }
            }
            if (altActive) {
                altActive = false
                controller.writeRaw("\u001B$ch")
                continue
            }
            when (ch) {
                '\n', '\r' -> controller.writeRaw("\n")
                else -> controller.writeRaw(ch.toString())
            }
        }
    }

    fun handleInputChange(newValue: String) {
        if (newValue.length < commandInput.length) {
            val deletedCount = commandInput.length - newValue.length
            repeat(deletedCount) {
                controller.writeRaw("\u007F")
            }
            commandInput = newValue
            return
        }
        if (newValue.length > commandInput.length) {
            val added = newValue.substring(commandInput.length)
            dispatchDirectInput(added)
        }
        commandInput = ""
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

            // Direct-to-Shell Terminal Area
            val terminalInteractionSource = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = terminalInteractionSource,
                        indication = null,
                    ) {
                        focusRequester.requestFocus()
                        keyboardController?.show()
                    }
            ) {
                SelectionContainer(
                    modifier = Modifier.fillMaxSize()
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

                BasicTextField(
                    value = commandInput,
                    onValueChange = ::handleInputChange,
                    modifier = Modifier
                        .size(1.dp)
                        .alpha(0.01f)
                        .focusRequester(focusRequester),
                    textStyle = TextStyle(color = Color.Transparent, fontSize = 1.sp),
                    cursorBrush = SolidColor(Color.Transparent),
                    singleLine = false,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.None)
                )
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
