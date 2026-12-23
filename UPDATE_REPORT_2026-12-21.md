# Repeateck update report — 21 Dec 2026

Scope: Fanoos-style course commerce features from Mustafa's screenshots, in
Repeateck's own blue/cyan/amber theme, Arabic RTL first. Working tree only —
nothing committed or pushed. Existing uncommitted ImageKit sample-URL changes
in `RepeateckRepository.kt` / `OfflineVideoManager.kt` preserved.

## Done

- **Data model** (`model/Models.kt`): Course gains `englishTitle`, `priceSdg`,
  `priceUsdCents`, `discountPercent`, `studentsCount`, `rating`, `ratingCount`,
  `certificateAvailable`, `certificateLocalPriceSdg` (default 29,000),
  `certificateIntlPriceSdg` (default 39,000), plus `isFree` / discounted-price
  helpers. New `CourseOrder` (certificate add-ons, coupon, totals SDG/USD,
  payment method, status awaiting_payment/pending_review/approved/rejected,
  payment proof url/note, reviewer) and `Coupon` models; `PaymentMethod` /
  `OrderStatus` enums.
- **Repository** (`data/RepeateckRepository.kt`): `observeMyOrders`,
  `observeAllOrders`, `validateCoupon` (coupons/{CODE}), `createOrder`
  (totals recomputed from course fields; bank transfer + proof note starts as
  pending_review), `submitPaymentProof`, `approveOrder` (batch: approve +
  enroll student), `rejectOrder`. Seed starter courses now carry sample
  prices (free / 29,000 SDG+$9 / 19,000 SDG+$6) — Mustafa to confirm real prices.
- **ViewModel**: `myOrders` flow, `validateCoupon`, `placeOrder`,
  `submitPaymentProof`, `approveOrder`, `rejectOrder` with snackbar messages.
- **Catalog cards**: discount badge, students count, lecture/duration meta,
  price pill (`29 ألف ج.س` / `29K SDG` / مجاني) via new
  `formatPriceSdg` / `formatPriceUsd`.
- **Course detail**: English subtitle, rating/students row, instructor card
  with verified icon + profile chip, stats row (lectures/duration/certificate),
  content/overview tabs, share + favourite actions, sticky bottom price +
  «اشترك الآن» bar for paid courses; paid-course lessons locked until enrolled.
- **Checkout screen** (new `ui/screens/CheckoutScreens.kt`): course summary,
  optional local (+29k) / international (+39k) certificate checkboxes (both
  selectable, order-later note), coupon field with live validation, order
  summary, sticky total + continue.
- **Payment screen**: bank transfer (SDG, transfer-details card with clearly
  marked placeholders, receipt-upload placeholder state + reference note) vs
  bank card (USD, instant-activation label, placeholder "provider not
  connected" state, submit disabled). Submitting creates the Firestore order
  and returns to course detail with a confirmation snackbar.
- **Home**: greeting with user name, WhatsApp support button (placeholder —
  number TODO), trainers row from course instructors, recommended header;
  existing search, category chips, continue-learning card and bottom nav kept.
- **Navigation**: new `RouteCheckout` / `RoutePayment` wired in
  `RepeateckAppRoot`; top/bottom bars hidden on checkout/payment like detail.
- **Strings**: 71 new strings in both `values` (English) and `values-ar`
  (Arabic), verified balanced (392/392, no duplicates, all R.string refs resolve).
- **Firestore rules**: course validation accepts optional commerce fields;
  new `orders` rules (student creates/reads own + attaches proof; admin or
  course instructor approves/rejects) and `coupons` rules (signed-in get,
  admin-only write/list). **Rules not deployed** — needs Mustafa's Firebase access.

## Not done / placeholder

- No compile/test run: no Java/Android SDK on this machine. Syntax, imports,
  brace balance and string references were checked by re-reading; a Gradle
  build on Mustafa's PC / Android Studio is still required.
- Receipt upload is a placeholder state only (no file picker / storage).
  Proof is stored as a note until Firebase Storage (or ImageKit) upload is wired.
- Card payment is UI + placeholder; no gateway, submit disabled for card.
- Bank account details are placeholders (`TO_BE_FILLED_BY_ADMIN` strings +
  `PaymentPlaceholders` constants). No real account invented.
- WhatsApp support button does not open a chat yet (no number).
- Admin order-review UI not built; `approveOrder`/`rejectOrder` exist in
  repository/ViewModel ready to wire into Admin dashboard.
- Instructor price editing UI not built; prices set via Firestore/seed for now.
- Favourite is local UI state only (not persisted).

## Risks

- Order totals are computed client-side (repository recomputes from course
  fields, but a modified client could still write wrong totals). Before real
  money: verify totals in a Cloud Function or tighten rules against course doc.
- Paid-course lesson locking is UI-level; lecture reads still allowed for
  published courses in rules. Real content gating needs rule changes
  (enrollment check) — careful, may break preview/instructor flows.
- `default_web_client_id` string is referenced by GoogleAuthHelper but does
  not exist in resources (comes from google-services.json, absent from repo) —
  Google Sign-In will not build/work until that file is added.
- Seed prices are samples from the screenshots; confirm before publishing.

## Needs Mustafa's permission / info

1. **Firebase console access or actions by Mustafa**: enable Google sign-in
   provider, add app SHA-1/SHA-256 (needs his signing keystore — debug and/or
   release), download `google-services.json` into `app/`, deploy updated
   `firestore.rules`. Harvey should not log in without his explicit approval
   and a safe sign-in route (no passwords/OTPs in chat).
2. **Bank transfer details**: bank name, account number, account holder name
   to replace placeholders.
3. **Card payment provider** choice (and whether USD card payments are
   feasible for his account/country) before any gateway work.
4. **WhatsApp support number** for the home support button.
5. **Real course prices** (SDG/USD), certificate prices confirmation, and any
   coupon codes to create in Firestore.
6. Approval to commit/push this working tree to GitHub after a local build.

---

## Fixes after Mustafa phone test — 21 Dec 2026 (items 1–11)

The APK Mustafa tested predates these fixes; a rebuild is required.
Nothing committed/pushed. Team member rebuilds in private Codespaces with
the same debug.keystore (same SHA already in Firebase).

1. **General computer-learning copy**: tagline/welcome/features/search/empty
   states/studio/admin strings EN+AR now speak about computer skills,
   programming and typing as one track. "Create Typing Course" → "Create
   Course"; Home Row/Speed/Accuracy topic chips gone (categories instead).
2. **Course price + category controls**: create/edit course dialogs have
   free toggle, SDG + USD price, discount %, and category picker.
   Categories CRUD (add/edit/delete, EN+AR names) in Studio and Admin,
   stored in Firestore `categories`; courses store `categoryId` + name.
   Renaming/deleting a category updates the instructor's courses (all
   courses when admin); deleted category → courses move to General.
3. **Lesson duration**: duration input removed. Video duration is probed
   with MediaMetadataRetriever when the lesson is added and corrected from
   ExoPlayer when played, then stored. Text/exercise lessons (new lesson
   types with a text body, readable in-app) have no duration anywhere.
4. **Certificate control**: per-course toggle + local/international prices
   in create/edit; detail stat and checkout add-ons only when enabled;
   order creation forces certificate off when disabled.
5. **Notifications badge**: counts only announcements newer than
   `users/{uid}.announcementsLastSeenAt`; opening Updates marks seen.
6. **Course deletion cascade**: lectures, join requests, every student's
   enrollment + lecture progress (collection-group), and course
   announcements are deleted; orders are cancelled (not erased). Offline
   downloads are tagged by course and purged on the deleter's device
   immediately and on each student's device when enrollments sync/launch,
   so deleted lessons are not playable offline. Downloads made before this
   build have no course tag and cannot be matched for purge.
7. **Safer delete flow**: confirmation shows enrolled-student count and
   requires typing the exact course name before Delete enables.
8. **Firestore rules** (updated in repo, NOT deployed): categories
   collection; `categoryId` on courses; lecture `contentType`/`textBody`,
   blank videoUrl + durationSec 0 for text/exercise; user
   `announcementsLastSeenAt`; orders allow `whatsapp_receipt` and
   `cancelled` status; collection-group list/delete for
   enrollments/lectureProgress by course instructor/admin; cascade queries
   filtered (instructorId/authorId) so rules can prove access. This
   addresses the PERMISSION_DENIED paths (starter seed removed, new
   collections/fields, cascade). Collection-group queries may need
   Firestore indexes (enrollments.courseId, lectureProgress.courseId) —
   console will prompt on first use. Deploying rules + indexes needs
   Mustafa's approval/Firebase access.
9. **Starter Courses removed**: button, ViewModel action and repository
   seed function deleted entirely (was triggering PERMISSION_DENIED).
10. **Home order**: greeting/WhatsApp, then search bar, then trainers row
    under search; hint "Search computer courses or trainers" EN+AR.
    WhatsApp support button now opens wa.me/249998339166.
11. **WhatsApp-only payment**: bank-transfer upload and card options
    removed from payment UI. Checkout keeps certificate/coupon summary;
    payment screen shows summary then one button that first saves the
    order as pending_review (`paymentMethod: whatsapp_receipt`), then
    opens https://wa.me/249998339166 with a prefilled Arabic/English
    message (course title, certificate choice, coupon, total incl.
    certificate, student name/email) for the student to attach the
    transfer receipt. Admin approves after Mustafa confirms the receipt.
    Legacy bank/card enum values kept so old orders still display.
    NOTE: admin order-review UI is still not built — approve/reject exist
    in repository/ViewModel; wiring into Admin dashboard is the next step
    so Mustafa can approve WhatsApp-confirmed orders in-app.

### Verification (no Java/Android SDK here)

- Strings EN/AR balanced: 428/428, no duplicates, all R.string refs
  resolve (except generated default_web_client_id / firestore_database_id
  from config files).
- Brace/paren balance and unused-import checks on edited files; call-site
  grep for changed signatures (createCourse/updateCourseDetails/addLecture/
  PaymentScreen/dialogs).
- Not compiled. Rebuild + real-phone retest required: Google Sign-In,
  create course with price/category, categories CRUD, add video/text
  lessons (duration appears for video only), certificate on/off in
  checkout, WhatsApp payment button + message, badge clears after
  opening Updates, delete-course flow + cascade, Arabic RTL.

---

## Fixes 12–13 — full-screen editors + cover images (21 Dec 2026)

12. **Standard full screens, not popups**: new
    `ui/screens/InstructorEditorScreens.kt` with `CourseEditorScreen`
    (create + edit) and `LessonsEditorScreen` (existing lessons with
    edit/delete + add/edit lesson form). Wired as routes
    `RouteCreateCourse`, `RouteEditCourse(courseId)`,
    `RouteManageLessons(courseId)` in `RepeateckAppRoot` (top/bottom bars
    hidden, back arrow + Cancel, Save/Create pops back). Studio and Admin
    now navigate to these pages; `CreateCourseDialog`, `EditCourseDialog`
    and `CourseLecturesEditorDialog` were deleted. Categories, delete-course
    and enrollment-request flows remain dialogs (out of scope). Lesson
    editing is new: edit button fills the form, Save calls new
    repository/ViewModel `updateLecture` (duration re-probed for video,
    course total duration adjusted).
13. **Cover images**: `coverUrl` on `Course` and `Lecture` models,
    repository create/update course + add/update lecture, ViewModel
    wrappers, and Firestore rules validation + key lists (rules NOT
    deployed). Both editor pages have a cover field: preview (Coil),
    image URL input, device picker (`OpenDocument`, persistable read
    permission), and remove-cover. Display: catalog cards, course detail
    header and checkout summary use `courseCoverModel()` (coverUrl when
    set, else bundled artwork by coverKey); lesson rows in course detail
    and the lessons editor show a thumbnail when set; player header shows
    a thumbnail and text/exercise lessons show a cover banner.
    IMPORTANT: a device-picked image is stored as its `content://` URI —
    device-local only until an upload host (e.g. ImageKit) is connected.
    The editor shows this note; an https image URL is the shareable route
    students can see. Also removed a stray duplicate
    `certificateAvailable` entry in the create-course payload.

### Verification (no Java/Android SDK here)

- Strings EN/AR balanced: 439/439, no duplicates, all R.string refs resolve.
- Brace/paren balance, unused-import and dialog-reference greps clean.
- Not compiled. Rebuild + phone retest: create/edit course as a page,
  manage lessons page, add/edit lesson, course + lesson cover by URL and
  by picker, covers in catalog/detail/lesson list/player, Arabic RTL.
  Deploy updated firestore.rules before coverUrl writes will succeed
  against production rules.

## Fixes 14–17 (v3 phone test, 21 Dec 2026 ~17:04 CAT)

14. **Delete FAILED_PRECONDITION**: new `firestore.indexes.json` with
    COLLECTION_GROUP indexes `enrollments.courseId` ASC and
    `lectureProgress.courseId` ASC (the only collection-group queries in
    code — grep verified); wired into `firebase.json`
    (`firestore.indexes`). Deploy with
    `firebase deploy --only firestore:indexes` (or full firestore deploy);
    indexes take minutes to build. Delete/count flows now show a friendly
    "index still being prepared, nothing was deleted" message instead of
    the raw error if the index is missing/building.
15. **Bottom nav label**: "My Learning" truncated to "My" → renamed
    "My Courses" / «دوراتي», nav labels single-line, no soft wrap, 11sp
    (bottom bar + rail).
16. **Categories & tags FULL PAGE** (`CategoriesScreen.kt`,
    `RouteManageCategories`; Studio/Admin buttons navigate there, popup
    `ManageCategoriesDialog` deleted). Lists categories-collection entries
    AND legacy category names already on existing courses (e.g. old
    typing-era categories), each with course count underneath; add/edit/
    delete categories (saving a legacy entry creates the category and
    points its courses at it; deleting moves courses to General). Tags
    section lists course `tags` (new `Course.tags` field + rules) and
    level values with counts; rename/delete a tag updates every course
    carrying it (tags list and/or level; deleting a level tag resets level
    to Beginner). Rules: `tags` allowed/validated, level relaxed to any
    1–40 char string so tag renames work — rules need redeploy with indexes.
17. **WhatsApp username**: +249998339166 "isn't on WhatsApp" → checkout and
    home support button now open `https://wa.me/mu.techland` (checkout
    keeps prefilled course/total/student message and pending-order flow);
    open-failed message names mu.techland. Local CheckoutScreens checked —
    no team-member build fix was missing locally; only the link changed.

### Verification (no Java/Android SDK here)
- Strings EN/AR balanced 454/454, no duplicates; R.string refs resolve
  (except generated `default_web_client_id` / existing
  `firestore_database_id`).
- Brace balance clean; popup references gone.
- Not compiled. Rebuild (same debug.keystore) + deploy rules+indexes, wait
  for indexes to finish building, then retest: delete course cascade,
  bottom nav label, categories page counts/legacy/tags, WhatsApp checkout
  opens mu.techland chat.

## Fix 18 + deploy status (21 Dec 2026 ~18:10 CAT)
- WhatsApp username mu.techland also failed ("user not on WhatsApp").
  Mustafa gave correct Sudanese number 0998338166; checkout + home
  support now open wa.me/249998338166 (verified in CheckoutScreens.kt
  and StudentScreens.kt; no old number/username left in app source).
  This supersedes fix 17's mu.techland link. v4b sent to team member
  to rebuild with same debug.keystore.
- Firestore rules + indexes for fixes 14-16 were deployed by Harvey
  with Mustafa's Firebase approval; delete cascade should work once
  indexes finish building.

## Arabic-mode English-leak audit (v4c, code only, not zipped/emailed)
- Fixed: 32 ViewModel snackbar paths showing raw `localizedMessage` (English Firebase errors) -> localized string only; UiState.Error sync message; GoogleAuthHelper sign-in + auth-error fallback; LecturePlayer ExoPlayer error -> localized fallback; cover-artwork chips (Homerow/Speed/Accuracy/Compose/Security/Cloud) -> stringResource EN/AR; common category labels (Computer Basics/Programming/Office Skills/Security/Networks) localized; WhatsApp receipt note -> stringResource.
- values-ar audit: 466/466 strings, no untranslated English (identical values only app name, language names, URL hint, format-only strings).
- Remaining by design: trainer-written course/lesson/category/tag/announcement text, user names/emails/device names, WhatsApp prefilled message is bilingual intentionally, 2 internal localizedMessage reads for index detection (not displayed).
