package io.github.theprismsystem.muninn.data

/** Reads one of the site's fixture files, which debug builds carry as assets. */
fun interface SampleReader {
    fun read(name: String): String
}

/** The site's sample data, which debug builds show tagged "Sample data". */
class SampleSource(
    private val reader: SampleReader,
) {
    fun load(): ResultsData =
        ResultsData(
            DataFormat.parseDataset(reader.read("sample/dataset.json")),
            DataFormat.parseCatalog(reader.read("sample/catalog.json")),
        )
}
