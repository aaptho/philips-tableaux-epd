# Philips Tableaux EPD

This library lets you control a Philips Tableaux e-paper display from your own app in a few key ways

- Show an image
- Schedule cold boot at a particular time
- Shut down

It does this by interfacing with a service in an undocumented built-in app called
`com.example.epdservice`, which controls the display hardware. Use this library from your own
Android app and install it on the display via USB.

Tested only against the **Philips Tableaux 25BDL4050I** so far. On that hardware, running two
boot-refresh-shutdown cycles per day lasts 3-4 months the built-in batteries.

## Display your first image

#### Add the library dependency

```kotlin
implementation("io.github.aaptho:philips-tableaux-epd:0.1.0")
```

#### Render the image

Size it exactly for your panel. The 25" Tableaux, for example, is 1800 × 3200.
Recommend writing a PNG and saving it in `getExternalFilesDir(null)`.
The firmware service opens the file from another Android process, so choose a path that the service
can read.

```kotlin
import android.content.Context
import io.github.aaptho.tableaux.epd.EpdServiceClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

suspend fun showImage(context: Context, png: File): Boolean {
    val display = EpdServiceClient(context)
    if (!display.bind()) return false

    return try {
        if (!display.awaitConnected()) return false
        withContext(Dispatchers.IO) {
            display.sendImageAndAwaitResult(png.absolutePath)
        }
    } finally {
        display.unbind()
    }
}
```

`bind()` asks Android to connect to the service. By default, `awaitConnected()` waits up to 10
seconds for the connection, and `sendImageAndAwaitResult()` waits up to 60 seconds for a
completion broadcast after sending the file path. The example returns `false` if Android
declines the binding request or either wait times out.

A `true` result means the client received a completion broadcast. Check the first image on the
panel itself. If the service connects but the image never appears, start by checking whether the
firmware can open the PNG.

## Boot-update-shutdown cycle

For use under battery power, have your app render a fresh image on each app launch, wait for
completion, and request shutdown. The examples below use an already-connected `EpdServiceClient`
named `display`. Run the power command before unbinding.

#### Shut down and boot again in one minute

`powerOff(seconds)` asks the firmware to shut down and set a one-time wake alarm for that many
seconds from now. For a first test, confirm the image is visible and run:

```kotlin
withContext(Dispatchers.IO) {
    display.powerOff(60)
}
```

Check that the display powers off, keeps showing the image, and boots about a minute later.

#### Schedule the next boot for a local time

Convert the desired time into seconds until the next wake. This example picks the next 07:00 in
the display's local time zone. It waits at least 60 seconds before waking again.

```kotlin
import java.time.Duration
import java.time.ZonedDateTime

val now = ZonedDateTime.now()
val sevenToday = now.toLocalDate().atTime(7, 0).atZone(now.zone)
val nextBoot = if (now < sevenToday) sevenToday else sevenToday.plusDays(1)
val secondsUntilBoot = Duration.between(now, nextBoot).seconds.toInt().coerceAtLeast(60)

withContext(Dispatchers.IO) {
    display.powerOff(secondsUntilBoot)
}
```

For a daily update, run this calculation again after your app starts on each boot.

For apps that stay awake, keep one client bound for as long as you need it. Use
`registerCallback()` followed by `getEPDInfo()` to receive panel information through the
`deviceInfo` flow. Register the callback again after reconnecting.

## Configuring your app to run at boot

To select your installed app programmatically, use a connected client and pass your app's
package name. This selects what the firmware launches when the display boots.

```kotlin
val bootApp = withContext(Dispatchers.IO) {
    display.setBootApp(context.packageName)
    display.getBootApp()
}
```

You can also select the app from the display's settings:

1. Plug the display into your computer using the micro-USB port; ADB does not work over the USB-A
   port
2. Build and install your app
3. Start screen mirroring
4. Use the built-in Philips settings app to set your app to the boot app

### Debugging tips

If using the APIs to shut down immediately after updating the display, build yourself a no-shutdown
flag that reads a file from the USB stick if present; otherwise, the immediate shutdown will make it
tricky to intercept for later updates or other display configuration.

## Hardware Details

On the 25BDL4050I, the firmware app is installed as `com.example.epdservice` and hosts
`USBConnectionService`. The AIDL files use that exact package name so their Binder interface
names match the firmware.

Panasonic NCR18650GA are one model of 18650 batteries that work.

## Other notes

See [RELEASING.md](RELEASING.md) for the publishing workflow. This independent project is
available under the [MIT License](LICENSE).
