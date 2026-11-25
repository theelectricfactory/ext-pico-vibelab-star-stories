package com.pico.theelectricfactory.vibelab.platform

import android.app.Application
import com.pico.spatial.ui.foundation.dsl.launch
import com.pico.theelectricfactory.vibelab.content.AudioSettings
import com.pico.theelectricfactory.vibelab.i18n.AppLanguageSetting
import com.pico.theelectricfactory.vibelab.mainApp

class SpatialApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Before any UI, so the first frame is already in the right language.
        AppLanguageSetting.load(this)
        AudioSettings.load(this)
        launch(::mainApp)
    }
}
