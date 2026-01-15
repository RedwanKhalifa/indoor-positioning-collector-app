# Indoor Localization Backend (Node + Express + MongoDB)

This project is a ready-to-run backend for your indoor localization system.
It is designed to run **locally on your laptop** and accept data from **Android and iOS devices**.

## Features

- Node.js + Express REST API
- MongoDB database (local or remote)
- CORS enabled for mobile apps
- Endpoints for:
  - Saving positions you select on the phone
  - Saving full sensor + BLE snapshots

## Project Structure

- `src/server.mjs` — app entrypoint
- `src/config/db.mjs` — MongoDB connection
- `src/routes/positionRoutes.mjs` — `/api/position` endpoints
- `src/routes/snapshotRoutes.mjs` — `/api/snapshot` endpoints

## Getting Started

1. **Install MongoDB Community Server** on your laptop and make sure it is running.
   - Default URI: `mongodb://localhost:27017`

2. **Install Node dependencies**

```bash
npm install
```

3. **Create your `.env` file**

```bash
cp .env.example .env
```

You can keep the defaults for local use.

4. **Run the server**

```bash
npm start
```

You should see:

```bash
Connected to MongoDB at mongodb://localhost:27017, db: indoor_localization
Server listening on port 8000
```

5. **Test the health endpoint**

Open in a browser or Postman:

- `http://localhost:8000/api/health`

You should get:

```json
{ "status": "ok" }
```

---

## API Endpoints

### 1. `POST /api/position`

Stores a single position sample, typically when you tap on a location in your phone app.

**Body (JSON):**

```json
{
  "phone_id": "redwan_pixel7",
  "x": 2,
  "y": 3,
  "floor": 2,
  "label": "Near door A",
  "timestamp": "2025-01-20T15:41:00.000Z"
}
```

- `phone_id` (required): String identifying the phone.
- `x`, `y` (required): Grid coordinates or meters.
- `floor` (optional): Floor number.
- `label` (optional): Human-readable label.
- `timestamp` (optional): ISO string. If omitted, server uses current time.

**Response:**

```json
{ "success": true, "id": "<insertedId>" }
```

### 2. `GET /api/position`

Fetches recent positions.

Query params:

- `phone_id` (optional)
- `limit` (optional, default: 100)

Example:

`GET http://localhost:8000/api/position?phone_id=redwan_pixel7&limit=20`

---

### 3. `POST /api/snapshot`

Stores a full sensor + BLE snapshot. You can send **any JSON** as long as it includes `phone_id`.

Example body:

```json
{
  "phone_id": "redwan_pixel7",
  "timestamp": 1737388810000,
  "accelerometer": { "x": 0.01, "y": 0.03, "z": 9.80 },
  "gyroscope": { "x": 0.002, "y": 0.001, "z": 0.003 },
  "magnetometer": { "x": -12, "y": 40, "z": 22 },
  "barometer": 1008.3,
  "ble": [
    { "beacon_id": "20:6e:f1:6d:f7:96", "rssi": -67 },
    { "beacon_id": "20:6e:f1:6c:c5:9a", "rssi": -72 }
  ]
}
```

The server will:

- Ensure `phone_id` exists
- Convert `timestamp` to a `Date` (or use current time)
- Insert into `snapshots` collection.

### 4. `GET /api/snapshot`

Fetch recent snapshots.

Query params:

- `phone_id` (optional)
- `limit` (optional, default: 50)

Example:

`GET http://localhost:8000/api/snapshot?phone_id=redwan_pixel7`

---

## Using from Android

You can call the backend with any HTTP client (Volley, Retrofit, etc.).

Example (pseudo-code):

```kotlin
val json = JSONObject().apply {
    put("phone_id", "redwan_pixel7")
    put("x", 3)
    put("y", 1)
    put("floor", 2)
    put("timestamp", System.currentTimeMillis())
}

val url = "http://<LAPTOP-IP>:8000/api/position"
```

Remember to replace `<LAPTOP-IP>` with your laptop’s IPv4 address on the network.

---

## Using from iOS

Yes, iOS support is absolutely possible. It is the **same backend**.

Example (Swift):

```swift
let url = URL(string: "http://<LAPTOP-IP>:8000/api/position")!
var request = URLRequest(url: url)
request.httpMethod = "POST"
request.setValue("application/json", forHTTPHeaderField: "Content-Type")

let body: [String: Any] = [
    "phone_id": "iphone_15_redwan",
    "x": 2,
    "y": 3,
    "floor": 2,
    "timestamp": ISO8601DateFormatter().string(from: Date())
]

request.httpBody = try JSONSerialization.data(withJSONObject: body)

let task = URLSession.shared.dataTask(with: request) { data, response, error in
    // Handle response
}
task.resume()
```

As long as the iOS device can reach the laptop’s IP, everything works.

---

## Notes

- Ensure your phone and laptop are on the same Wi‑Fi network or hotspot.
- If you're on campus Wi‑Fi, direct device connections may be blocked; using a hotspot is safer.
- If you ever deploy to the cloud (e.g., MongoDB Atlas + a cloud VM), your Android and iOS code can keep using the same endpoints, just with a different base URL.

Happy hacking 🎯