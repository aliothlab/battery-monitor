// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.data

import java.io.Closeable
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A shell with root access. It stays open, as starting one for each command is slow. */
class RootShell private constructor(private val process: Process) : Closeable {
	private val input = process.outputStream.writer()
	private val output = process.inputStream.bufferedReader()

	/** Commands must not overlap. */
	private val mutex = Mutex()

	/** The output of [command], or null if it failed. Its own input is empty, as the next command would be read from it. */
	suspend fun run(command: String): String? = mutex.withLock {
		runInterruptible(Dispatchers.IO) {
			try {
				input.write("{ $command\n} < /dev/null\necho \"$END$?\"\n")
				input.flush()
				val lines = ArrayList<String>()
				do lines += output.readLine() ?: throw IOException() while (!lines.last().startsWith(END))
				lines.dropLast(1).joinToString("\n").takeIf { lines.last() == "${END}0" }
			} catch (_: IOException) {
				null
			}
		}
	}

	override fun close() = process.destroy()

	companion object {
		private const val END = "end of output "

		/** Asks for root access. Null if it is not granted. */
		suspend fun open(): RootShell? {
			val process = try {
				ProcessBuilder("su").redirectError(File("/dev/null")).start()
			} catch (_: IOException) {
				return null
			}
			val shell = RootShell(process)
			var granted = false
			try {
				granted = shell.run("id -u") == "0"
				return shell.takeIf { granted }
			} finally {
				if (!granted) shell.close()
			}
		}
	}
}
