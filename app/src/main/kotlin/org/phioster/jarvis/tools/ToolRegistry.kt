package org.phioster.jarvis.tools

/** Die verdrahteten Werkzeuge, nachschlagbar nach Namen. */
class ToolRegistry(private val werkzeuge: List<Tool>) {
    fun find(name: String): Tool? = werkzeuge.firstOrNull { it.spec.name == name }
    fun specs(): List<ToolSpec> = werkzeuge.map { it.spec }
}
