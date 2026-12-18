package com.beykus.beygram.data.tdlib

import com.beykus.beygram.domain.model.GiftUpgradeExamples
import org.drinkless.tdlib.TdApi

/** Keep server sample groups independent. A backdrop may have its own color swatch, never a combined gift preview. */
internal fun TdApi.GiftUpgradePreview.toGiftUpgradeExamples(): GiftUpgradeExamples {
    val backdropSamples = backdrops.orEmpty().asSequence()
        .mapNotNull { backdrop ->
            val name = backdrop?.name.exampleName() ?: return@mapNotNull null
            val colors = backdrop?.colors?.takeIf {
                it.centerColor in 0..0xFFFFFF && it.edgeColor in 0..0xFFFFFF
            }?.let { GiftUpgradeExamples.BackdropColors(it.centerColor, it.edgeColor) }
            name to colors
        }
        .distinctBy { it.first }
        .take(6)
        .toList()
    return GiftUpgradeExamples(
        models = models.orEmpty().asSequence().map { it?.name.exampleName() }.exampleNames(),
        symbols = symbols.orEmpty().asSequence().map { it?.name.exampleName() }.exampleNames(),
        backdrops = backdropSamples.map { it.first },
        backdropColors = backdropSamples.mapNotNull { (name, colors) -> colors?.let { name to it } }.toMap(),
    )
}

private fun String?.exampleName(): String? = this?.trim()?.takeIf(String::isNotBlank)?.take(100)

private fun Sequence<String?>.exampleNames(): List<String> =
    filterNotNull().distinct().take(6).toList()
