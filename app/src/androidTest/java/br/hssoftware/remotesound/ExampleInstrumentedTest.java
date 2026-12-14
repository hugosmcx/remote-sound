package br.hssoftware.remotesound;

import android.content.Context;

import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.assertion.ViewAssertions.doesNotExist;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withEffectiveVisibility;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static androidx.test.espresso.matcher.ViewMatchers.Visibility.VISIBLE;
import static org.junit.Assert.*;

/**
 * Instrumented test, which will execute on an Android device.
 *
 * @see <a href="http://d.android.com/tools/testing">Testing documentation</a>
 */
@RunWith(AndroidJUnit4.class)
public class ExampleInstrumentedTest {
    @Test
    public void useAppContext() {
        // Context of the app under test.
        Context appContext = InstrumentationRegistry.getInstrumentation().getTargetContext();
        assertEquals("br.hssoftware.remotesound", appContext.getPackageName());
    }

    @Test
    public void homeScreenShowsArtistLibrary() {
        try (ActivityScenario<MainActivity> ignored = ActivityScenario.launch(MainActivity.class)) {
            onView(withId(R.id.catalog_settings_button)).check(matches(isDisplayed()));
            onView(withId(R.id.catalog_status))
                    .check(matches(withEffectiveVisibility(VISIBLE)));
            onView(withId(R.id.catalog_items_container))
                    .check(matches(withEffectiveVisibility(VISIBLE)));
            onView(withText(R.string.artists_section)).check(matches(isDisplayed()));
            onView(withText("MÚSICA DO SEU JEITO")).check(doesNotExist());
            onView(withText("Sua biblioteca começa aqui")).check(doesNotExist());
        }
    }

    @Test
    public void settingsScreenOffersCatalogAndStorageActions() {
        try (ActivityScenario<MainActivity> ignored = ActivityScenario.launch(MainActivity.class)) {
            onView(withId(R.id.catalog_settings_button)).perform(
                    androidx.test.espresso.action.ViewActions.click());
            onView(withId(R.id.catalog_url_input)).check(matches(isDisplayed()));
            onView(withId(R.id.refresh_catalog_button)).check(matches(isDisplayed()));
            onView(withId(R.id.clear_local_data_button)).check(matches(isDisplayed()));
        }
    }
}