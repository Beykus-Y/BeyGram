package com.beykus.beygram.data.tdlib

import com.beykus.beygram.domain.model.GiftUpgradeExamples
import org.drinkless.tdlib.TdApi

/** Only names of server-provided samples. Keep groups separate; never construct a predicted gift. */
internal fun TdApi.GiftUpgradePreview.toGiftUpgradeExamples(): GiftUpgradeExamples =
    GiftUpgradeExamples(
        models = models.orEmpty().asSequence().map { it?.name }.exampleNames(),
        symbols = symbols.orEmpty().asSequence().map { it?.name }.exampleNames(),
        backdrops = backdrops.orEmpty().asSequence().map { it?.name }.exampleNames(),
    )

private fun Sequence<String?>.exampleNames(): List<String> =
    mapNotNull { it?.trim()?.takeIf(String::isNotBlank)?.take(100) }.distinct().take(6).toList()
