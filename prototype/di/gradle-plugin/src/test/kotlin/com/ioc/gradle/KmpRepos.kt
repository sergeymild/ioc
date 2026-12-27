package com.ioc.gradle

fun KmpFixture.plainClass(path: String, name: String, value: String, packageName: String = "fixture.data") {
    write(
        path,
        """
        package $packageName

        import fixture.api.UserRepo

        class $name : UserRepo {
            override fun name(): String {
                return "$value"
            }
        }
        """
    )
}

fun KmpFixture.createPlain() {
    create()
    delete("data/src/jvmMain/kotlin/JvmUserRepo.kt")
    delete("data/src/iosMain/kotlin/IosUserRepo.kt")
    for (platform in listOf("jvm", "ios")) {
        plainClass("data/src/${platform}Main/kotlin/${platform}Repo.kt", "PlainRepo", "$platform shared")
    }
}

fun KmpFixture.errors(vararg tasks: String): List<String> {
    return buildAndFail(*tasks).output.lines().filter { it.startsWith("e: ") }
}
