// The one error type the native code throws: a step that failed, in words the owner sees.
#pragma once

#include <string>

/** A step that failed, in words the owner sees. */
struct Failure {
    std::string reason;
};
