package com.photosweep.app

import android.Manifest
import android.content.Intent
import androidx.test.rule.GrantPermissionRule
import org.junit.Rule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Приближение в «Все фото подряд»: щипок двумя пальцами приближает, приближенное фото
 * не улетает в корзину от движения пальцем, а после возврата свайп снова работает.
 * Нужна учебная галерея (push2.sh) и выданный доступ к фото.
 */
@RunWith(AndroidJUnit4::class)
class ZoomTest {
    @get:Rule
    val access: GrantPermissionRule = GrantPermissionRule.grant(
        Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO,
    )

    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    @Test fun pinchZoomsAndBlocksSwipe() {
        val context = InstrumentationRegistry.getInstrumentation().context
        val intent = context.packageManager.getLaunchIntentForPackage("com.photosweep.app")!!
            .putExtra("reset", true).putExtra("screen", "all")
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        val card = device.wait(Until.findObject(By.res("topCard")), 15_000)
        assertNotNull("нет карточки", card)
        Thread.sleep(1_000)

        card.pinchOpen(0.8f, 1_500)
        assertNotNull("щипок не приблизил", device.wait(Until.findObject(By.res("zoomBadge")), 3_000))

        // Приближенное фото двигается, а не уходит в корзину.
        device.findObject(By.res("topCard")).swipe(Direction.LEFT, 0.8f, 1_500)
        Thread.sleep(800)
        assertFalse("приближенное фото ушло в корзину", device.hasObject(By.res("openTrash")))

        // Касание по значку возвращает фото целиком, и свайп снова работает.
        device.findObject(By.res("zoomBadge")).click()
        assertTrue(device.wait(Until.gone(By.res("zoomBadge")), 3_000))
        Thread.sleep(500)
        device.findObject(By.res("topCard")).swipe(Direction.LEFT, 0.9f, 3_000)
        assertNotNull("свайп после возврата не сработал", device.wait(Until.findObject(By.res("openTrash")), 5_000))
    }
}
