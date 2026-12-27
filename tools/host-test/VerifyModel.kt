// أداة اختبار مضيف: يفك نموذج MIM2 بمحلل التطبيق نفسه ويطبع ملخصًا.
// GPL-3.0-or-later. ليست جزءًا من التطبيق.
package com.owl.mimar
import java.io.File
fun main(args: Array<String>) {
    val bytes = File(args[0]).readBytes()
    val t0 = System.nanoTime()
    val d = DwgModelParser.parse(bytes, args.getOrElse(1) { "model" })
    val ms = (System.nanoTime() - t0) / 1_000_000
    val kinds = d.entities.groupingBy { it.kind }.eachCount()
    println("entities=${d.entities.size} paper=${d.paperEntities.size} " +
        "layers=${d.layers.size} warnings=${d.dwgWarnings} code=${d.dwgWarningCode} " +
        "units=${d.units} parse_ms=$ms")
    println("kinds=$kinds")
    println("bounds=${d.bounds.joinToString(",") { "%.3f".format(it) }}")
    println("skipped=${d.skipped.entries.sortedByDescending { it.value }}")
    println("texts=${d.texts().take(5).map { it.text }}")
}
