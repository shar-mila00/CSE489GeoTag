**GEO-TAG: SMART GEO-TAGGED LANDMARKS (CSE 489 LAB EXAM v5)**

HOW TO RUN:

1. Put your API key in local.properties (not committed to git):
       LANDMARK_API_KEY=<your key>
   (Alternatives: LANDMARK_API_KEY in gradle.properties, -PLANDMARK_API_KEY=... or an
   environment variable of the same name.) The app shows a dialog if no key is set.
2. Open in Android Studio, run on an emulator/device (minSdk 24).
3. Location: grant the permission when asked. On the emulator, set a position in
   Extended controls > Location.



1. PROJECT OVERVIEW:


GeoTag is an Android app (Kotlin) that communicates with the faculty-given REST API 
(https://labs.anontech.info/cse489/exm3/api.php) to view, visit, filter, add and delete
geo-tagged landmarks. Each landmark has a title, latitude/longitude, an image and a
server-computed score.


2. FEATURES IMPLEMENTED:


- Bottom navigation with 4 tabs: Map, Landmarks, Activity, Add/View.
- Map (MapTiler): centered on Bangladesh, one marker per landmark, tap a
  marker for details + a Visit button. Marker color runs red (lowest score) to green
  (highest score) relative to the scores returned by the server; a legend explains it.
- Landmarks list: title, score and image per row; search by title, minimum-score filter,
  sort by score (ascending/descending), refresh, visit and delete (with UNDO).
- Visit: gets the current GPS location (asks for permission), POSTs visit_landmark, receives
  a job_id and WorkManager polls get_job_status in the background. When the job finishes
  the distance is shown in a message and in the Activity tab; failures show a dialog.
- Activity: recent visits with landmark name, visit time and distance (or status:
  queued / calculating / failed).
- Add/View: title, latitude/longitude (auto-filled from GPS), image (photo picker; resized
  and compressed to fit the 2 MB limit), sent as multipart/form-data. Also lists deleted
  landmarks so they can be restored (restore_landmark).
- Soft delete: deleted landmarks disappear from list and map; landmarks removed on the
  server disappear on the next refresh; the app never crashes on changed data.
- Errors: Snackbar messages for success, dialogs for failures, HTTP errors (403/404/...)
  translated to readable text.


3. API USAGE:


Base URL: https://labs.anontech.info/cse489/exm3/api.php   (key sent on every request)
- GET  ?action=get_landmarks
- POST ?action=visit_landmark      JSON {landmark_id, user_lat, user_lon} -> {job_id, status}
- GET  ?action=get_job_status&job_id=ID   polled until status is done (distance, meters)
                                          or failed (error)
- POST ?action=create_landmark     multipart/form-data: title, lat, lon, image
- POST ?action=delete_landmark     form-urlencoded: id
- POST ?action=restore_landmark    form-urlencoded: id
Retrofit + OkHttp + Gson. Image paths from the API are relative and are prefixed with the
base URL.


4. OFFLINE STRATEGY:


- Room is the single source of truth. get_landmarks results are mirrored into Room; the
  UI only observes Room (Flow), so cached landmarks (and Coil-cached images) show offline.
- Visits are always saved first in the visit_records table. When offline (or the server
  can't be reached) the row stays "queued"; WorkManager sends it when a network is
  available. The same table is the Activity history.
- Deletes made offline are hidden immediately and sent later by the same worker.
- Rows the server no longer returns are removed from the cache on the next refresh.


5. ARCHITECTURE USED:

- Single activity + 4 fragments, repository pattern, Room as source of truth, Kotlin
  coroutines/Flow, WorkManager for background work.
- MainActivity owns the location permission, the visit flow and the "visit finished" messages.
- LandmarkRepository: all network/DB logic. VisitWorker/SyncScheduler: one unique
  WorkManager job (network constraint, exponential backoff) that (1) drains queued
  visits/deletes and (2) polls pending jobs every few seconds until they resolve, then
  refreshes landmarks so the new score appears.
- Room code generation uses KSP (Room's annotationProcessor does not process Kotlin).


6. CHALLENGES FACED & SOLUTIONS

- App crashed on launch: Room's generated AppDatabase_Impl was missing because the build
  used annotationProcessor instead of KSP for Kotlin code. Fixed by adding KSP + Room 2.7.2.
- Asynchronous visits: the distance is not in the visit response. Solved with WorkManager
  polling of get_job_status instead of blocking the UI.
- Multipart upload: raw JSON leaves $_FILES empty server-side, so @Multipart is used.
- Offline queue persistence: queued visits live in Room and survive app restarts.
- Edge-to-edge (targetSdk 35): window insets are applied so content isn't hidden.
- Took a long time to connect my api to the backend server for landmark creation

