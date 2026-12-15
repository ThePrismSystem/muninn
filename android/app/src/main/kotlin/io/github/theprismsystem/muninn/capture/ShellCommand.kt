package io.github.theprismsystem.muninn.capture

/**
 * Whether the shell service may run [args]: only listing SurfaceFlinger's layers, or one
 * layer's frame latency. A layer name is one line of `--list` output, so it is never empty
 * and never holds a control character.
 */
fun allowedCommand(args: List<String>): Boolean {
    val layer = args.lastOrNull().orEmpty()
    return args == LIST_LAYERS ||
        (args == latencyCommand(layer) && layer.isNotEmpty() && layer.none(Char::isISOControl))
}
