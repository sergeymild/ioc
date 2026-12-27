package com.example.feature

import com.ioc.Inject
import com.ioc.Singleton

@Singleton
class Settings

class Draft

class EditorScreen {
    @Inject
    lateinit var settings: Settings

    @Inject
    lateinit var draft: Draft
}
