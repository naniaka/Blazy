package com.blazy.app.core

import android.content.Context
import kotlinx.coroutines.*
import java.io.*

/**
 * Manages a real POSIX shell process.
 * stdin → write(), stdout/stderr → onOutput callback.
 * Copilot CLI (`gh copilot`) is invoked through this shell.
 */
class TerminalSession(
    private val context: Context,
    private val onOutput: (String) -> Unit,
    private val onExit: (Int) -> Unit
) {
    private var process: Process? = null
    private var writer: BufferedWriter? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    val isRunning: Boolean get() = process?.isAlive == true

    fun start() {
        if (isRunning) return

        val env = buildEnv()
        val pb = ProcessBuilder("/system/bin/sh").apply {
            environment().putAll(env)
            redirectErrorStream(true) // merge stderr → stdout
            directory(context.filesDir)
        }

        process = pb.start()
        writer = BufferedWriter(OutputStreamWriter(process!!.outputStream))

        // Stream reader coroutine
        scope.launch {
            val reader = BufferedReader(InputStreamReader(process!!.inputStream))
            try {
                val buf = CharArray(4096)
                var n: Int
                while (reader.read(buf).also { n = it } != -1) {
                    val chunk = String(buf, 0, n)
                    withContext(Dispatchers.Main) { onOutput(chunk) }
                }
            } catch (_: IOException) {}

            val code = runCatching { process!!.waitFor() }.getOrElse { -1 }
            withContext(Dispatchers.Main) { onExit(code) }
        }

        // Emit welcome message and check for gh / Copilot CLI
        write("echo '🔥 Blazy Terminal Ready'")
        write("echo ''")
        write("which gh >/dev/null 2>&1 && echo '✔ GitHub CLI (gh) found' || echo '⚠ gh not found. Install: https://cli.github.com'")
        write("gh copilot --version 2>/dev/null && echo '✔ Copilot CLI ready' || echo '  → Install Copilot CLI: gh extension install github/gh-copilot'")
        write("echo ''")
        write("PS1='blazy\\$ '")
    }

    /** Write a line of input to the shell's stdin. */
    fun write(input: String) {
        scope.launch(Dispatchers.IO) {
            try {
                writer?.write(input + "\n")
                writer?.flush()
            } catch (_: IOException) {}
        }
    }

    /** Send raw bytes (for special keys, ctrl sequences, etc.) */
    fun writeRaw(data: String) = write(data)

    /** Ask Copilot CLI to suggest a command for [question]. */
    fun copilotSuggest(question: String) {
        write("gh copilot suggest -t shell \"${question.replace("\"", "\\\"")}\"")
    }

    /** Ask Copilot CLI to explain a command. */
    fun copilotExplain(command: String) {
        write("gh copilot explain \"${command.replace("\"", "\\\"")}\"")
    }

    fun resize(@Suppress("UNUSED_PARAMETER") cols: Int, @Suppress("UNUSED_PARAMETER") rows: Int) {
        // stty size hints — best-effort on Android
        write("stty cols $cols rows $rows 2>/dev/null || true")
    }

    fun stop() {
        write("exit")
        scope.launch(Dispatchers.IO) {
            delay(500)
            process?.destroyForcibly()
        }
    }

    fun destroy() {
        scope.cancel()
        process?.destroyForcibly()
        writer?.runCatching { close() }
    }

    private fun buildEnv(): Map<String, String> {
        val filesDir = context.filesDir.absolutePath
        // Try to pick up Node/npm and gh from common Termux paths
        val extraPath = listOf(
            "/data/data/com.termux/files/usr/bin",
            "/data/data/com.termux/files/usr/local/bin",
            "$filesDir/bin",
            "/system/bin",
            "/system/xbin"
        ).joinToString(":")
        return mapOf(
            "PATH" to "$extraPath:${System.getenv("PATH") ?: "/system/bin"}",
            "HOME" to filesDir,
            "TERM" to "xterm-256color",
            "LANG" to "en_US.UTF-8",
            "GH_NO_UPDATE_NOTIFIER" to "1"
        )
    }
}
