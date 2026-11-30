# SPARK

**Make any outlet smart. See exactly which appliance is using your electricity.**

SPARK is an Android app that works with an ESP32 smart-outlet adapter. The adapter measures power with a PZEM-004T meter and reads an RFID tag to identify the appliance. The app shows live readings over Bluetooth Low Energy (BLE). The adapter sends each finished session over Wi-Fi to a backend, so the app can show consumption per appliance and per group.

SPARK is a prototype. You can also [run it without hardware](#optional-run-without-hardware), but that isn't needed to use the real adapter.

## Contents

- [How it works](#how-it-works)
- [App features](#app-features)
- [Repository layout](#repository-layout)
- [Set up and use SPARK](#set-up-and-use-spark)
- [Troubleshooting](#troubleshooting)
- [Technical reference](#technical-reference)
- [Optional: Run without hardware](#optional-run-without-hardware)
- [Identifiers that keep the old name](#identifiers-that-keep-the-old-name)

---

## How it works

Your electricity bill shows one total. It doesn't say which appliance, or whose, is responsible. SPARK is an attachment rather than a replacement: the adapter plugs into an existing outlet, and appliances plug into the adapter. Give each appliance plug an RFID tag, name the tag once in the app, and its consumption is tracked under that name.

```mermaid
flowchart LR
    T["Appliance plug<br/>with RFID tag"] --> E["SPARK adapter<br/>ESP32 + PZEM-004T + MFRC522"]
    E -- "BLE: live readings, every 1 s" --> A["Android app"]
    E -- "Wi-Fi: HTTP POST per finished session" --> B["Kotlin backend"]
    A -- "HTTP: names, groups, history" --> B
    B --> D[("MariaDB database")]
```

| Purpose | Path | Data |
| :--- | :--- | :--- |
| Live view | ESP32 to phone over BLE | Readings and the active appliance ID |
| Saved history | ESP32 to backend over Wi-Fi | One summary per finished session |
| Names, groups, and history | Phone to backend over the network | Requests and responses over HTTP |

A possible future direction, outside this prototype's scope, is to build the same technology directly into outlets.

Live readings travel directly from the ESP32 to the phone, so they don't need the backend. Custom names, groups, and history do. The adapter only knows raw IDs, such as an RFID tag's ID. Names are stored in the database and applied when data is read, so renaming an appliance also renames it in past sessions.

---

## App features

These work with the real adapter:

| Feature | Needs | Details |
| :--- | :--- | :--- |
| Connect to the adapter | BLE | **Manual Bluetooth Connection** scans for the adapter and connects to the first match. It reconnects automatically after a dropped connection. |
| Live readings | BLE | Watts, volts, amperes, energy (Wh), frequency, power factor, and a graph of recent power |
| Active appliance | BLE; backend for custom names | Shows the tag's custom name, or the raw ID. A load with no tag read shows as `unknown_id`. |
| Name the outlet | Live connection and backend | Pencil icon on the **Real-Time** tab |
| Consumption and history | Backend | The **Devices** tab shows the total of all stored sessions, totals per group, and each appliance's sessions with outlet, time, duration, and Wh. Pull down to refresh. |
| Name an appliance | Backend | **+**, then **Manual Input** |
| Create a group | Backend | **+**, then **Create Group**. Selecting an appliance that is already in a group moves it. |
| Change server addresses | None | Gear icon in the top bar |

The **Real-Time** tab also shows two warnings. **High voltage** appears at 242 V or more. A **Grid Surge** badge appears at 242 V or more, and also when no appliance is detected but the reading is above 0.5 W. These are simple thresholds in the app, so the badge doesn't by itself confirm an electrical surge.

Not available yet:

| Item | Status |
| :--- | :--- |
| **Connect thru NFC** | Disabled placeholder. The intended design is to tap the phone on an NFC tag on the adapter to connect. The firmware has no NFC support either. |
| **Use NFC** (in the **+** menu) | Disabled placeholder |
| Deleting or renaming groups, or removing an appliance from a group | The app has no controls for these |

**Demo PY Script** and **Switch to Demo PY Script** work only with the [Python simulator](#optional-run-without-hardware). Don't use them with the real adapter.

---

## Repository layout

| Path | Contents |
| :--- | :--- |
| [`final_ino/SPARK_ESP32_PZEM004T/`](final_ino/SPARK_ESP32_PZEM004T/SPARK_ESP32_PZEM004T.ino) | **ESP32 firmware for the real hardware.** Use this sketch. |
| `spark/android/` | Android app |
| `spark/backend/` | Kotlin backend (Spring Boot) |
| [`spark/database/spark_init.sql`](spark/database/spark_init.sql) | Database setup script for a new installation |
| [`spark_db.sql`](spark_db.sql) | phpMyAdmin dump containing tables and stored rows. Not needed for setup. |
| [`SPARK_ESP32_PZEM004T/archive/`](SPARK_ESP32_PZEM004T/archive/SPARK_ESP32_PZEM004T.ino) | Earlier real-meter sketch, kept for reference |
| [`sim/spark_adapter_sim.py`](sim/spark_adapter_sim.py) | Optional Python simulator |
| [`sim/SPARK_ESP32_multiple_streams/`](sim/SPARK_ESP32_multiple_streams/SPARK_ESP32_multiple_streams.ino) | Optional ESP32 sketch with simulated meter readings |

---

## Set up and use SPARK

Commands start from the repository root unless a step changes folders.

### What you need

**Hardware**

- An ESP32 DevKit V1 board
- A PZEM-004T power meter (the sketch uses the `PZEM004Tv30` library)
- An MFRC522 (RC522) RFID reader, and tags for your appliance plugs
- A physical Android phone with BLE, running Android 8.0 (API 26) or newer
- A PC to run the database and backend

**Software**

| Tool | Used for |
| :--- | :--- |
| XAMPP (MariaDB) | Database. The setup script uses `groups` as an unquoted table name, which MySQL 8 reserves, so use MariaDB. |
| JDK 17 or newer | Backend (compiles for Java 17) |
| Android Studio with Android SDK 36 | Android app. Its Gradle daemon is configured for JDK 25. |
| Arduino IDE, or another tool that builds Arduino sketches | Firmware |

**Network:** the ESP32 and phone must both be able to reach the PC on port 8080. The simplest setup is all three on the same local network. The ESP32 also needs internet access to get the time from an NTP server. Without a synchronized clock, sessions aren't sent.

### Step 1: Set up the database

1. In the XAMPP Control Panel, start **MySQL** (XAMPP's MariaDB server).
2. Import [`spark/database/spark_init.sql`](spark/database/spark_init.sql) on the **Import** tab in phpMyAdmin. Or run this in Bash or Command Prompt, with the `mysql` client on your `PATH` (PowerShell doesn't support `<`):

   ```bash
   mysql -u root < spark/database/spark_init.sql
   ```

This creates the `kilowhat_db` database with the `outlets`, `groups`, `appliances`, and `sessions` tables.

The script uses `CREATE TABLE IF NOT EXISTS`, so it doesn't update tables that already exist. If your tables are from an older version, back up any data you need, drop `kilowhat_db`, and import again. Dropping it deletes all saved names, groups, and sessions.

### Step 2: Start the backend

```bash
cd spark/backend
./gradlew bootRun          # Windows PowerShell: .\gradlew.bat bootRun
```

You can instead open `spark/backend` in IntelliJ IDEA and run `SparkApplication.kt`.

When the log shows that Tomcat has started on port 8080, check the backend from the PC (in Windows PowerShell, type `curl.exe`):

```bash
curl http://localhost:8080/api/health
# {"status":"ok","database":"up"}
```

By default, the backend connects to MariaDB at `127.0.0.1:3306` as `root` with an empty password. It listens on all network interfaces. To change these settings, edit [`application.yml`](spark/backend/src/main/resources/application.yml) or set these environment variables:

| Variable | Default |
| :--- | :--- |
| `KILOWHAT_DB_URL` | `jdbc:mariadb://127.0.0.1:3306/kilowhat_db` |
| `KILOWHAT_DB_USER` | `root` |
| `KILOWHAT_DB_PASSWORD` | empty |
| `KILOWHAT_BIND_ADDRESS` | `0.0.0.0` |
| `KILOWHAT_PORT` | `8080` |

Find the PC's local IP address (`ipconfig` on Windows) and allow inbound connections to port 8080 through its firewall. The next steps call this address `<PC-IP>`. The backend uses plain HTTP and has no authentication, so run it only on a network you trust.

### Step 3: Build and install the Android app

1. In [`spark/android/app/build.gradle.kts`](spark/android/app/build.gradle.kts), the default server addresses point to `192.168.18.68`, a specific PC on a local network. You can change `BACKEND_BASE_URL`'s default to `http://<PC-IP>:8080/` before building, or set the address in the app afterward.
2. In Android Studio, choose **Open** and select the `spark/android` folder.
3. Wait for Gradle sync to finish, select your phone, and press **Run**.
4. In the app, tap the gear icon. Set **Backend URL** to your PC's address. Entering just the IP address adds `http://` and port 8080. Tap **Save**.

The app remembers saved addresses. **Reset to default**, then **Save**, restores the built-in values. The **Simulator URL** field isn't used with real hardware, but it must contain a valid address before you can save, so leave its default.

If you connect the phone by USB, you can instead run `adb reverse tcp:8080 tcp:8080` and use `http://localhost:8080/` in the app. This applies only to the phone. The ESP32 still needs `<PC-IP>`.

### Step 4: Wire the adapter

> **Warning:** The adapter works with mains voltage, which can kill. Have a qualified person wire it. Never connect the PZEM's mains terminals to the ESP32 or a breadboard.

The firmware uses these ESP32 pins:

| Module | Module signal | ESP32 pin |
| :--- | :--- | :--- |
| MFRC522 | SS (often labeled SDA) | GPIO 21 |
| MFRC522 | RST | GPIO 22 |
| MFRC522 | SCK | GPIO 18 |
| MFRC522 | MISO | GPIO 19 |
| MFRC522 | MOSI | GPIO 23 |
| PZEM-004T | TX | GPIO 13 (ESP32 receive) |
| PZEM-004T | RX | GPIO 14 (ESP32 transmit) |

This table covers only the signal pins set in the code. It isn't a full wiring diagram. Follow your modules' documentation for power, ground, logic voltage levels, and mains wiring. If your PZEM-004T uses a split-core current transformer (CT) clamp, put it around the live wire only. A clamp around both live and neutral reads about zero.

### Step 5: Configure and upload the firmware

1. Open [`final_ino/SPARK_ESP32_PZEM004T/SPARK_ESP32_PZEM004T.ino`](final_ino/SPARK_ESP32_PZEM004T/SPARK_ESP32_PZEM004T.ino).
2. Install ESP32 board support, then install the `MFRC522` library and the `PZEM004Tv30` library (by mandulaj). `WiFi`, `WebServer`, `HTTPClient`, `SPI`, and BLE come with ESP32 board support.
3. In the **USER CONFIGURATION** section, replace the values in the file with your own:

   | Setting | Set it to |
   | :--- | :--- |
   | `WIFI_SSID` | Your Wi-Fi network name |
   | `WIFI_PASSWORD` | Your Wi-Fi password |
   | `BACKEND_URL` | `http://<PC-IP>:8080/api/sessions`. Don't use `localhost`, which would mean the ESP32 itself. |
   | `OUTLET_ID` | An ID for this outlet, up to 50 characters. The default is `OUTLET_NODE_01`. |

   Don't commit your real Wi-Fi credentials to Git.
4. Select the board (**ESP32 Dev Module** for a DevKit board) and its port, then upload.
5. Open the serial monitor at **115200** baud. Check for messages that BLE is advertising, Wi-Fi is connected, and the clock is synchronized. `[PZEM]` read-failure messages mean the ESP32 isn't getting valid data from the meter.

The clock is set to UTC+08:00 in the code. After Wi-Fi connects, the serial monitor also shows an address such as `http://<ESP32-IP>/`. Open it to view recent log messages in a browser. This page has no password.

BLE advertises as `Kilowhat_OUTLET_NODE_01`. This name is set separately by `BLE_DEVICE_NAME`; changing `OUTLET_ID` doesn't change it. Keep the `Kilowhat_` prefix.

### Step 6: Connect over Bluetooth

1. Power the adapter and turn on the phone's Bluetooth.
2. On the **Real-Time** tab, tap **Manual Bluetooth Connection**.
3. Grant the requested permission: nearby devices on Android 12 or newer, or location on Android 11 or older. If Bluetooth is off, the app asks you to turn it on.
4. Wait for the header to show **Connected to SPARK_OUTLET_NODE_01**. The app displays the `Kilowhat_` prefix as `SPARK_`.

You don't choose a device or pair it in Android's Bluetooth settings. The app scans for up to 15 seconds and connects to the first matching adapter, so power only one if you need a particular one. The firmware accepts up to three BLE connections at once.

### Step 7: Watch live readings

Plug an appliance into the adapter and turn it on.

- A load **above 4 W** starts a session immediately. A tag isn't required.
- Until a tag is read, the appliance is `unknown_id`. The reader looks for a tag while the load is present, so you can leave the tag near the reader or tap it. Once read, the **whole current session** is assigned to that tag.
- After reading a tag, the firmware stops scanning until the load drops to 4 W or less.

**Wait more than 5 seconds when you switch appliances.** If a new load appears during the 5-second cooldown, the firmware continues the previous session. It starts a separate session only if it then reads a different tag and the previous session already had a tag. If the new appliance has no tag, its energy is added to the previous appliance. If the previous session was `unknown_id`, a tag read now claims that whole session.

To name the outlet, tap the pencil icon next to its ID and enter a name, such as `Living Room Left`.

### Step 8: Save a session and view its history

1. Run a tagged appliance. The meter's energy counter must increase during the session, so very short or low-power tests may be discarded.
2. Turn off or unplug the appliance. Keep the adapter powered.
3. After the load has stayed at 4 W or less for 5 seconds, the session closes. The serial monitor shows `backend accepted session` when the upload succeeds. The saved end time is when the cooldown started.
4. In the app, open the **Devices** tab and pull down to refresh. A new tag appears under **Unknown / Unassigned** with its raw ID.
5. Tap the appliance to see its sessions.
6. To name it, tap **+**, then **Manual Input**. Enter the raw ID exactly as shown, and a name such as `Fridge`. If that appliance is active on the live connection, the ID is already filled in.
7. To group appliances, tap **+**, then **Create Group**. Enter a name, such as `Maria's Devices`, and select the appliances.

All sessions without a tag are combined under `unknown_id`.

**Failed uploads aren't retried or saved on the ESP32.** A session is lost if the ESP32's clock wasn't synchronized when the session started or ended, Wi-Fi is disconnected, or the backend doesn't accept the request. For some failures, including a disconnected network or a rejected request, the serial monitor prints the session data. Open session state is held only in memory, so restarting or powering off the ESP32 also loses it.

---

## Troubleshooting

| Problem | What to check |
| :--- | :--- |
| Backend doesn't start, or the health check fails | Is MariaDB running in XAMPP? Was the setup script imported? Check the backend log. |
| App shows **SPARK adapter not found** | Is the ESP32 powered and advertising? Are three other devices already connected? Tap **Retry**. |
| App says the device doesn't support BLE | Use a physical phone with BLE. |
| **No data from adapter** | The app has received no readings for 3 seconds. Check the adapter's power, distance, and serial monitor. |
| Live readings don't change | The firmware keeps sending the last good values when a meter read fails, and the app doesn't flag this. Look for `[PZEM] Read failed` in the serial monitor, then check the meter wiring. |
| Appliance stays `unknown_id` | Check the RFID wiring and hold the tag near the reader while the load is above 4 W. |
| Live readings work but names or history don't load | Check the backend, the app's **Backend URL**, the network, and the PC's firewall. |
| Session doesn't appear in **Devices** | Pull to refresh, then check the serial monitor. Look for a discarded session, an unsynchronized clock, or a failed upload. Check `BACKEND_URL`. |

---

## Technical reference

### Firmware session rules

| Rule | Value |
| :--- | :--- |
| Meter reading and BLE update interval | About 1 second |
| Load detection | Power above 4 W |
| Cooldown before a session closes | 5 seconds at 4 W or less |
| Smallest session sent | 0.01 Wh |
| Session energy | Difference between the meter's cumulative energy at the end and start |

The 4 W limit controls session detection only. Live readings show the meter's values, including those of 4 W or less. These rules apply to the [real-hardware firmware](final_ino/SPARK_ESP32_PZEM004T/SPARK_ESP32_PZEM004T.ino). The other sketches and the Python simulator behave differently.

### BLE interface

| Item | Value |
| :--- | :--- |
| Device name | `Kilowhat_OUTLET_NODE_01` |
| Service UUID | `6e400001-b5a3-f393-e0a9-e50e24dcca9e` |
| Telemetry characteristic (read and notify) | `6e400003-b5a3-f393-e0a9-e50e24dcca9e` |

Telemetry is JSON with these fields: `outlet_id`, `active_appliance_rfid` (`NONE` when no load is detected), `voltage`, `current`, `power`, `watts`, `energy` (the meter's cumulative Wh), `frequency`, `power_factor`, `meter_ok`, and `meter_age_ms`. The app doesn't currently use `meter_ok` or `meter_age_ms`.

### Session upload

The firmware sends this JSON to `POST /api/sessions` (example values):

```json
{
  "outlet_id": "OUTLET_NODE_01",
  "appliance_rfid": "04A1B2C3",
  "start_timestamp": "2026-11-08T10:15:00+08:00",
  "end_timestamp": "2026-11-08T10:15:18+08:00",
  "total_wh_consumed": 12.0000
}
```

The backend accepts sessions from outlets and appliances that haven't been named. A tag ID from the firmware is written in uppercase hexadecimal without separators.

### Backend API

| Endpoint | Purpose |
| :--- | :--- |
| `POST /api/sessions` | Save a finished session |
| `GET /api/groups/summary` | Total consumption, group totals, and appliances in each group |
| `POST /api/groups` | Create a group and assign appliances |
| `GET /api/appliances/summary` | Totals for each appliance |
| `GET /api/appliances/{rfid}` | Look up an appliance's name |
| `GET /api/appliances/{rfid}/sessions` | One appliance's sessions, newest first |
| `POST /api/appliances/register` | Name an appliance, assign it to a group, or both |
| `GET /api/outlets/{outletId}` | Look up an outlet's name |
| `POST /api/outlets/register` | Name an outlet |
| `GET /api/health` | Check the backend and database |

### Database tables

| Table | Stores |
| :--- | :--- |
| `outlets` | Outlet ID and optional custom name |
| `groups` | Group name |
| `appliances` | Appliance ID, optional custom name, and optional group |
| `sessions` | Outlet ID, appliance ID, start and end times (stored as UTC), and Wh used |

---

## Optional: Run without hardware

**Skip this section if you're using the real adapter.** The Python simulator stands in for the ESP32, meter, and RFID reader. It lets you try the app, backend, and database without electronics. It uses HTTP instead of BLE, so it doesn't test Bluetooth or the firmware.

```mermaid
flowchart LR
    P["Simulator control panel"] --> S["Python simulator on PC"]
    S -- "HTTP on port 8001, polled by the app" --> A["Android app"]
    S -- "HTTP POST per finished session" --> B["Kotlin backend"]
    A --> B
    B --> D[("MariaDB database")]
```

### Start the simulator

You need Python 3.8 or newer with `tkinter` (on some Linux distributions, install `python3-tk`). Set up the [database](#step-1-set-up-the-database), [backend](#step-2-start-the-backend), and [app](#step-3-build-and-install-the-android-app), then run:

```bash
cd sim
python spark_adapter_sim.py
```

A control panel opens, and logs appear in the terminal.

| Option | Meaning | Default |
| :--- | :--- | :--- |
| `--host` | Address the simulator's server listens on | `0.0.0.0` |
| `--port` | Port for the simulated Bluetooth link | `8001` |
| `--backend-url` | Where finished sessions are sent | `http://localhost:8080/api/sessions` |
| `--stray-interval` | Average seconds between stray-current blips on an empty outlet (`0` turns them off) | `40` |

### Point the app to the simulator

In the app's gear menu, set **both** the backend and simulator addresses.

| Setup | Backend URL | Simulator URL | Extra step |
| :--- | :--- | :--- | :--- |
| Android emulator | `http://10.0.2.2:8080/` | `http://10.0.2.2:8001/` | None |
| Phone over USB | `http://localhost:8080/` | `http://localhost:8001/` | Run `adb reverse tcp:8080 tcp:8080` and `adb reverse tcp:8001 tcp:8001` |
| Phone over Wi-Fi | `http://<PC-IP>:8080/` | `http://<PC-IP>:8001/` | Allow ports 8080 and 8001 through the PC's firewall |

### Demo walkthrough

1. On the **Real-Time** tab, tap **Demo PY Script**.
2. In the control panel, enter an Appliance ID (for example `RFID_TAG_A771B`) and a duration, choose **Active**, and click **Plug in appliance**.
3. Wait for the timer to end, or click **Remove appliance**. After a 5-second cooldown, the simulator sends the session.
4. Open the **Devices** tab to view, name, and group the appliance, as in [step 8](#step-8-save-a-session-and-view-its-history).

### Simulator controls

| Control | What it does |
| :--- | :--- |
| Appliance ID | Stands in for the RFID tag. If empty, it uses `unknown_id`. |
| Seconds | How long the appliance stays plugged in |
| Active / Standby | Active draws power. Standby stays below 4 W and reads as 0 W. |
| **Plug in appliance** | Plugs in the simulated appliance |
| **Remove appliance** | Unplugs it early and starts the cooldown |

### Simulator behavior

These describe the simulator, not the real hardware:

- Plugging in the same ID during the cooldown continues the session. Plugging in a different ID sends the previous session immediately and starts a new one.
- An empty outlet reads about 230 V. Noise from 0 to 3 W is shown as 0 W. Stray-current blips from 2 to 15 W never start or add to a session, because no appliance ID is present. (On the real adapter, any load above 4 W starts a session, even without a tag.)
- Energy is calculated from simulated power once per second. Each Appliance ID draws a similar wattage between runs, with small changes.
- Live data includes only outlet ID, appliance ID, watts, volts, and amperes.
- The app must pair first. The simulator's server uses `POST /pair`, `GET /ble-stream`, and `POST /unpair`.
- Sessions under 0.01 Wh are discarded. If an upload fails, the session data is printed in the terminal and isn't saved.
- In the terminal, `[HW ][# BLE]` marks hardware messages, where `#` is `1` when the app is paired and `0` otherwise. `[WIFI]` marks uploads.

### ESP32 sketch with simulated readings

[`SPARK_ESP32_multiple_streams.ino`](sim/SPARK_ESP32_multiple_streams/SPARK_ESP32_multiple_streams.ino) runs on a real ESP32 with real BLE, Wi-Fi, and an RFID reader, but simulates the meter. A pushbutton on GPIO 4 stands in for plugging and unplugging, and each simulated session lasts up to 60 seconds. Connect to it with **Manual Bluetooth Connection**, not **Demo PY Script**. Read the notes and set the configuration values at the top of the file before uploading. It's for low-voltage breadboard testing only. **Don't connect mains voltage.**

---

## Identifiers that keep the old name

SPARK was previously named Kilowhat. These identifiers keep the old name for compatibility. Before renaming one, update everything that depends on it at the same time.

| Identifier | Why it stays |
| :--- | :--- |
| BLE device name `Kilowhat_OUTLET_NODE_01` and prefix `Kilowhat_` | The firmware advertises the name. The app matches the prefix or service UUID, and displays the prefix as `SPARK_`. |
| Database `kilowhat_db` | Existing installations and saved data use it. |
| Environment variables starting with `KILOWHAT_` | Existing local setups may set them. |
| Android application ID `com.kilowhat.app` | Changing it would install a separate app instead of updating the existing one. The Kotlin package and namespace are `com.spark.app`. |
| Simulator HTTP `Server` header `KilowhatNode/1.0` | Part of the simulator's HTTP responses |
| Text and class names in the `.ino` sketches, such as the browser log page title **Kilowhat Serial Monitor** | The firmware still uses them. |
| `kilowhat-key.jks` | Signing keystore file. The Gradle build scripts don't reference it. |
