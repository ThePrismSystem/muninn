package io.github.theprismsystem.muninn.session

import io.github.theprismsystem.muninn.data.Catalog
import io.github.theprismsystem.muninn.data.DataFormat
import io.github.theprismsystem.muninn.data.fixture

/** The site's sample catalog, which the session rules are tested against. */
internal fun sampleCatalog(): Catalog = DataFormat.parseCatalog(fixture("sample/catalog.json"))

internal fun Catalog.player(id: String) = players.first { it.id == id }
