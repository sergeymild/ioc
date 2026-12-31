package com.ioc

fun noGraphMessage(type: String, place: String): String {
    return "Cannot build $type, this program has no graph. Requested by $place. " +
        "Set ioc { graph.set(true) } in the module that builds the framework or executable."
}

fun noCodeMessage(type: String, place: String): String {
    return "Cannot build $type, the graph has no code for it. Requested by $place. " +
        "The module that calls the generated function needs the com.ioc.di plugin."
}

expect fun Throwable.explained(type: String, place: String): Throwable
