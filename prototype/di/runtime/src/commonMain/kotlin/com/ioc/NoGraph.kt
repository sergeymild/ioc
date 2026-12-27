package com.ioc

fun noGraphMessage(type: String, place: String): String {
    return "Cannot build $type, this program has no graph. Requested by $place. " +
        "Set ioc { graph.set(true) } in the module that builds the framework or executable."
}

expect fun Throwable.explained(type: String, place: String): Throwable
