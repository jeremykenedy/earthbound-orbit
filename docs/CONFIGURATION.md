# Configuration

Open Earthbound Orbit from the TV launcher or device screensaver settings. The remote-friendly settings page includes a full-screen preview. Values persist locally and apply the next time a screensaver session starts.

| Setting | Default | Choices |
|---|---|---|
| Star density | Balanced | Sparse, Balanced, Dense, Packed, Random |
| Earth rotation | Natural | Slow, Natural, Fast, Random |
| Atmosphere glow | Subtle | Off, Subtle, Bright, Random |
| Camera movement | Slow orbit | Steady, Gentle drift, Slow orbit, Random |
| Moving clouds | Balanced | Off, Wisps, Balanced, Storm, Random |
| Cloud movement | Natural | Slow, Natural, Brisk, Random |
| Sunlight | Daylight | Daylight, Sunrise, Crescent, Random |
| Framing | Full | Wide, Full, Close, Random |
| Exposure | Balanced | Cinema, Balanced, Bright, Random |
| Frame rate | Balanced | Battery (15), Balanced (30), Smooth (60), Random |
| Randomize all settings each start | Off | Off, On |

Each setting can be randomized on its own. Enabling global randomization selects every setting again when the DreamService starts.

The app's settings provider exposes its schema and current values at:

- `content://com.jeremykenedy.earthboundorbit.settings/schema`
- `content://com.jeremykenedy.earthboundorbit.settings/settings`

The schema cursor has `key`, `title`, `type`, `default`, `choices`, and `randomAllowed` columns. The settings cursor has `key` and `value`. To update one value, call `ContentResolver.update()` on `/settings` with `ContentValues` containing `key` and `value`. The provider rejects unknown keys and values. `randomize_all` uses a boolean string; other settings use strings from the listed choices.

These app-specific controls are available through this activity and provider. The Fire TV UI's screensaver picker selects installed dreams but does not currently expose a generic settings editor.

Cloud detail comes from the bundled Earth photograph and moves on a separate sphere. The original photograph also contains clouds. The additional layer provides visible independent motion without a network connection. Sunlight and atmosphere use the camera position and a spherical normal, including an ocean highlight near the sun reflection.

## Current screenshots

These are direct 1.1.0 captures from Google TV API 34 at 1920 by 1080. The second preview was captured 1.2 seconds later.

<table><tr>
<td><img src="../art/screenshots/preview-v1.1.0-google-tv-api34.png" alt="Earthbound Orbit preview"><br>Preview</td>
<td><img src="../art/screenshots/later-v1.1.0-google-tv-api34.png" alt="The animated scene 1.2 seconds later"><br>Later frame</td>
<td><img src="../art/screenshots/settings-v1.1.0-google-tv-api34.png" alt="Earthbound Orbit settings on Google TV"><br>Settings</td>
</tr></table>
