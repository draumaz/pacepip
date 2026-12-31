package xyz.draumaz.workout

import android.content.res.Configuration
import android.os.LocaleList
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppLanguageTest {
    @Test fun manifestAdvertisesEnglishAndRussianToSettings() {
        val app = RuntimeEnvironment.getApplication()
        val android = "http://schemas.android.com/apk/res/android"
        // Robolectric's package parser omits localeConfig from ApplicationInfo.
        val config = app.assets.openXmlResourceParser("AndroidManifest.xml").use { xml ->
            while (xml.next() != XmlPullParser.END_DOCUMENT) {
                if (xml.eventType == XmlPullParser.START_TAG && xml.name == "application")
                    return@use xml.getAttributeResourceValue(android, "localeConfig", 0)
            }
            error("Missing application element")
        }
        val languages = mutableSetOf<String>()
        app.resources.getXml(config).use { xml ->
            while (xml.next() != XmlPullParser.END_DOCUMENT) {
                if (xml.eventType != XmlPullParser.START_TAG) continue
                if (xml.depth == 1) assertEquals("locale-config", xml.name)
                else {
                    assertEquals("locale", xml.name)
                    languages += xml.getAttributeValue(android, "name")
                }
            }
        }
        assertEquals(setOf("en", "ru"), languages)
    }

    @Test fun appLanguageTakesPriorityOverThePhoneLanguage() {
        val app = RuntimeEnvironment.getApplication()
        fun labels(locales: String): Pair<String, String> {
            val context = app.createConfigurationContext(Configuration().apply {
                setLocales(LocaleList.forLanguageTags(locales))
            })
            return context.getString(R.string.history) to context.workoutLabel("Aerobics")
        }

        assertEquals("Workout history" to "Aerobics", labels("en,ru-RU"))
        assertEquals("История тренировок" to "Аэробика", labels("ru,en-US"))
    }
}
