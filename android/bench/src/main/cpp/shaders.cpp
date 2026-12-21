#include "shaders.h"

#include <algorithm>
#include <map>
#include <utility>

namespace render {

namespace {

struct TranslatedSource {
    Stage stage;
    int kilobytes;
    const uint32_t *code;
    size_t words;
};

// The generated arrays and kTranslatedSources, a row for each template and size, smallest first.
#include "translated_modules.inc"

using Table = std::map<std::pair<Stage, int>, std::vector<uint32_t>>;

const Table &table() {
    static const Table built = [] {
        Table out;
        for (const TranslatedSource &source : kTranslatedSources)
            out[{source.stage, source.kilobytes}] = std::vector<uint32_t>(source.code, source.code + source.words);
        return out;
    }();
    return built;
}

} // namespace

const std::vector<uint32_t> &translatedModule(Stage stage, int kilobytes) {
    const Table &modules = table();
    auto at = modules.lower_bound({stage, kilobytes});
    if (at == modules.end() || at->first.first != stage)
        at = std::prev(modules.lower_bound({stage, 1 << 30}));
    return at->second;
}

} // namespace render
