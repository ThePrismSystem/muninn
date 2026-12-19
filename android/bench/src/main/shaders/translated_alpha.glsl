// The alpha test, as Vulkan's compare ops number it: 0 never, 1 less, 2 equal, 3 less or equal,
// 4 greater, 5 not equal, 6 greater or equal, 7 always.
layout(constant_id = 1) const uint ALPHA_FUNCTION = 7u;

bool alphaPasses(float value, float reference) {
    switch (ALPHA_FUNCTION) {
    case 0u: return false;
    case 1u: return value < reference;
    case 2u: return value == reference;
    case 3u: return value <= reference;
    case 4u: return value > reference;
    case 5u: return value != reference;
    case 6u: return value >= reference;
    default: return true;
    }
}

// Every texture loaded, at the index the draw's block names, and one sampler.
layout(set = 1, binding = 0) uniform texture2D textures[];
layout(set = 1, binding = 1) uniform sampler textureSampler;
