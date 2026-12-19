const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const STUDENT_UID = "student_alice";
const OTHER_STUDENT_UID = "student_bob";
const INSTRUCTOR_UID = "instructor_carol";
const ADMIN_UID = "admin_mustafa";
const ADMIN_EMAIL = "mustafaasmael1234@gmail.com";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(msOffset = 5000) {
  return new Date(Date.now() - msOffset);
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user: denied across all collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("courses").where("status", "==", "published").get());
  await assertFails(unauthDb.collection("users").doc(STUDENT_UID).get());
  await assertFails(unauthDb.collection("announcements").where("published", "==", true).get());
  await assertFails(
    unauthDb.collection("courses").doc("c1").set({
      title: "Hack",
      subtitle: "Sub",
      description: "Desc",
      category: "Mobile",
      level: "Beginner",
      coverKey: "compose",
      instructorId: STUDENT_UID,
      instructorName: "Alice",
      status: "published",
      drmProtected: true,
      lectureCount: 0,
      totalDurationSec: 0,
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );
});

test("User registration: prevents self-role escalation and protects PII", async () => {
  const aliceDb = testEnv.authenticatedContext(STUDENT_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();
  const bobDb = testEnv.authenticatedContext(OTHER_STUDENT_UID, {
    email: "bob@example.com",
    email_verified: true,
  }).firestore();

  const ts = pastDate(10000);
  // Valid student creation (omitting optional null fields like photoUrl/fcmToken)
  await assertSucceeds(
    aliceDb.collection("users").doc(STUDENT_UID).set({
      uid: STUDENT_UID,
      displayName: "Alice Student",
      email: "alice@example.com",
      role: "student",
      status: "active",
      notificationsEnabled: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Self-escalation to admin or instructor on create must fail
  await assertFails(
    bobDb.collection("users").doc(OTHER_STUDENT_UID).set({
      uid: OTHER_STUDENT_UID,
      displayName: "Bob Escalator",
      email: "bob@example.com",
      role: "admin",
      status: "active",
      notificationsEnabled: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Self-update of role must fail
  await assertFails(
    aliceDb.collection("users").doc(STUDENT_UID).update({
      role: "instructor",
      updatedAt: pastDate(1000),
    })
  );

  // Self-update of allowed fields succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(STUDENT_UID).update({
      notificationsEnabled: false,
      fcmToken: "fcm_abc_123",
      updatedAt: pastDate(1000),
    })
  );

  // Cross-user PII read & list must fail for non-admin
  await assertFails(bobDb.collection("users").doc(STUDENT_UID).get());
  await assertFails(bobDb.collection("users").get());
});

test("Email spoofing test: unverified admin email is rejected", async () => {
  const spoofDb = testEnv.authenticatedContext("spoof_uid", {
    email: ADMIN_EMAIL,
    email_verified: false,
  }).firestore();

  await assertFails(spoofDb.collection("users").get());
  await assertFails(spoofDb.collection("courses").get());
});

test("Bootstrapped admin: can manage users, promote instructors, and manage all courses", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    const ts = pastDate(20000);
    await db.collection("users").doc(INSTRUCTOR_UID).set({
      uid: INSTRUCTOR_UID,
      displayName: "Carol Instructor",
      email: "carol@example.com",
      role: "student",
      status: "active",
      notificationsEnabled: true,
      createdAt: ts,
      updatedAt: ts,
    });
  });

  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();

  // Admin lists all users
  await assertSucceeds(adminDb.collection("users").get());

  // Admin promotes Carol to instructor
  await assertSucceeds(
    adminDb.collection("users").doc(INSTRUCTOR_UID).update({
      role: "instructor",
      updatedAt: pastDate(1000),
    })
  );

  // Admin creates a published course & lecture
  const ts = pastDate(10000);
  await assertSucceeds(
    adminDb.collection("courses").doc("course_drm_101").set({
      title: "DRM Media Architecture",
      subtitle: "Widevine & encrypted offline vaulting",
      description: "Deep dive into secure video delivery on Android.",
      category: "Security",
      level: "Intermediate",
      coverKey: "security",
      instructorId: INSTRUCTOR_UID,
      instructorName: "Carol Instructor",
      status: "published",
      drmProtected: true,
      lectureCount: 1,
      totalDurationSec: 320,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    adminDb.collection("courses").doc("course_drm_101").collection("lectures").doc("lec_1").set({
      courseId: "course_drm_101",
      instructorId: INSTRUCTOR_UID,
      courseStatus: "published",
      title: "Widevine L1 Pipeline",
      summary: "License acquisition and MediaDrm sessions.",
      moduleTitle: "Module 1: DRM Foundations",
      orderIndex: 0,
      videoUrl: "https://storage.googleapis.com/wvmedia/cenc/h264/tears/tears.mpd",
      drmLicenseUrl: "https://proxy.uat.widevine.com/proxy?provider=widevine_test",
      drmScheme: "widevine",
      durationSec: 320,
      allowOfflineVault: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("Instructor ownership & student catalog/enrollment/progress queries", async () => {
  const ts = pastDate(20000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(INSTRUCTOR_UID).set({
      uid: INSTRUCTOR_UID,
      displayName: "Carol Instructor",
      role: "instructor",
      status: "active",
      notificationsEnabled: true,
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("courses").doc("course_pub").set({
      title: "Jetpack Compose Mastery",
      subtitle: "Modern declarative Android UI",
      description: "Build adaptive Compose interfaces.",
      category: "Android",
      level: "Beginner",
      coverKey: "compose",
      instructorId: INSTRUCTOR_UID,
      instructorName: "Carol Instructor",
      status: "published",
      drmProtected: true,
      lectureCount: 1,
      totalDurationSec: 180,
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("courses").doc("course_draft").set({
      title: "Draft Internal Course",
      subtitle: "Unpublished",
      description: "Not published yet.",
      category: "Android",
      level: "Advanced",
      coverKey: "cloud",
      instructorId: INSTRUCTOR_UID,
      instructorName: "Carol Instructor",
      status: "draft",
      drmProtected: true,
      lectureCount: 0,
      totalDurationSec: 0,
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("courses").doc("course_pub").collection("lectures").doc("lec_pub_1").set({
      courseId: "course_pub",
      instructorId: INSTRUCTOR_UID,
      courseStatus: "published",
      title: "State & Coroutines",
      summary: "Reactive StateFlow patterns.",
      moduleTitle: "Module 1",
      orderIndex: 0,
      videoUrl: "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ForBiggerBlazes.mp4",
      drmScheme: "aes_vault",
      durationSec: 180,
      allowOfflineVault: true,
      createdAt: ts,
      updatedAt: ts,
    });
  });

  const aliceDb = testEnv.authenticatedContext(STUDENT_UID).firestore();
  const carolDb = testEnv.authenticatedContext(INSTRUCTOR_UID).firestore();

  // Unfiltered courses query fails for student
  await assertFails(aliceDb.collection("courses").get());

  // Filtered published courses query succeeds for student
  await assertSucceeds(aliceDb.collection("courses").where("status", "==", "published").get());

  // Student cannot read draft course
  await assertFails(aliceDb.collection("courses").doc("course_draft").get());

  // Instructor can list own courses (including drafts)
  await assertSucceeds(carolDb.collection("courses").where("instructorId", "==", INSTRUCTOR_UID).get());

  // Student can read published lectures via filtered query
  await assertSucceeds(
    aliceDb.collection("courses").doc("course_pub").collection("lectures")
      .where("courseStatus", "==", "published").get()
  );

  // Student enrolls & updates lecture progress
  await assertSucceeds(
    aliceDb.collection("users").doc(STUDENT_UID).collection("enrollments").doc("course_pub").set({
      userId: STUDENT_UID,
      courseId: "course_pub",
      courseTitle: "Jetpack Compose Mastery",
      completedLecturesCount: 0,
      totalLecturesCount: 1,
      progressPercent: 0,
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(STUDENT_UID).collection("lectureProgress").doc("lec_pub_1").set({
      userId: STUDENT_UID,
      courseId: "course_pub",
      lectureId: "lec_pub_1",
      positionSec: 45,
      durationSec: 180,
      completed: false,
      offlineDownloaded: true,
      createdAt: pastDate(4000),
      updatedAt: pastDate(4000),
    })
  );

  // Partial update on progress succeeds; shadow ghost field or future timestamp fails
  await assertSucceeds(
    aliceDb.collection("users").doc(STUDENT_UID).collection("lectureProgress").doc("lec_pub_1").update({
      positionSec: 180,
      completed: true,
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(STUDENT_UID).collection("lectureProgress").doc("lec_pub_1").update({
      positionSec: 180,
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Another student cannot read Alice's progress
  const bobDb = testEnv.authenticatedContext(OTHER_STUDENT_UID).firestore();
  await assertFails(bobDb.collection("users").doc(STUDENT_UID).collection("lectureProgress").get());
});

test("Announcements: instructor/admin can broadcast, students can list published", async () => {
  const ts = pastDate(15000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(INSTRUCTOR_UID).set({
      uid: INSTRUCTOR_UID,
      displayName: "Carol Instructor",
      role: "instructor",
      status: "active",
      notificationsEnabled: true,
      createdAt: ts,
      updatedAt: ts,
    });
  });

  const carolDb = testEnv.authenticatedContext(INSTRUCTOR_UID).firestore();
  const aliceDb = testEnv.authenticatedContext(STUDENT_UID).firestore();

  await assertSucceeds(
    carolDb.collection("announcements").doc("ann_1").set({
      title: "New DRM Lecture Live",
      message: "Module 2 is now ready for offline vaulting.",
      courseId: "course_pub",
      courseTitle: "Jetpack Compose Mastery",
      authorId: INSTRUCTOR_UID,
      authorName: "Carol Instructor",
      priority: "normal",
      targetAudience: "all",
      published: true,
      createdAt: pastDate(3000),
      updatedAt: pastDate(3000),
    })
  );

  // Student filtered query succeeds; unfiltered query fails
  await assertSucceeds(aliceDb.collection("announcements").where("published", "==", true).get());
  await assertFails(aliceDb.collection("announcements").get());

  // Student cannot publish announcement
  await assertFails(
    aliceDb.collection("announcements").doc("ann_fake").set({
      title: "Fake",
      message: "Unauthorized",
      authorId: STUDENT_UID,
      authorName: "Alice",
      priority: "urgent",
      targetAudience: "all",
      published: true,
      createdAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );
});

test("Instructor: atomic batch creation of course + lectures succeeds", async () => {
  const ts = pastDate(15000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(INSTRUCTOR_UID).set({
      uid: INSTRUCTOR_UID,
      displayName: "Carol Instructor",
      role: "instructor",
      status: "active",
      notificationsEnabled: true,
      createdAt: ts,
      updatedAt: ts,
    });
  });

  const carolDb = testEnv.authenticatedContext(INSTRUCTOR_UID).firestore();
  const batch = carolDb.batch();
  const courseRef = carolDb.collection("courses").doc("course_typing_homerow");
  batch.set(courseRef, {
    title: "Home Row Foundations",
    subtitle: "Build muscle memory across A-S-D-F and J-K-L-;",
    description: "Learn proper finger placement and rhythm.",
    category: "Home Row",
    level: "Beginner",
    coverKey: "homerow",
    instructorId: INSTRUCTOR_UID,
    instructorName: "Carol Instructor",
    status: "published",
    drmProtected: true,
    lectureCount: 1,
    totalDurationSec: 320,
    createdAt: pastDate(2000),
    updatedAt: pastDate(2000),
  });
  batch.set(courseRef.collection("lectures").doc("lec_typing_homerow_1"), {
    courseId: "course_typing_homerow",
    instructorId: INSTRUCTOR_UID,
    courseStatus: "published",
    title: "1. Finding the Home Row",
    summary: "Finger posture and tactile bumps.",
    moduleTitle: "Module 1",
    orderIndex: 0,
    videoUrl: "https://cdn.repeateck.com/lessons/homerow-1.mp4",
    drmScheme: "aes_vault",
    durationSec: 320,
    allowOfflineVault: true,
    createdAt: pastDate(2000),
    updatedAt: pastDate(2000),
  });
  await assertSucceeds(batch.commit());
});

test("Promoted admin: can run atomic batch seeding of course + lecture + announcement", async () => {
  const ts = pastDate(20000);
  const PROMOTED_ADMIN_UID = "promoted_admin_mustafabm";
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(PROMOTED_ADMIN_UID).set({
      uid: PROMOTED_ADMIN_UID,
      displayName: "Mustafa Instructor",
      email: "mustafabm216@gmail.com",
      role: "student",
      status: "active",
      notificationsEnabled: true,
      createdAt: ts,
      updatedAt: ts,
    });
  });

  const rootAdminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();

  const promoteBatch = rootAdminDb.batch();
  promoteBatch.update(rootAdminDb.collection("users").doc(PROMOTED_ADMIN_UID), {
    role: "admin",
    status: "active",
    updatedAt: pastDate(5000),
  });
  promoteBatch.set(rootAdminDb.collection("admins").doc(PROMOTED_ADMIN_UID), {
    uid: PROMOTED_ADMIN_UID,
    grantedBy: ADMIN_UID,
    createdAt: pastDate(5000),
  });
  await assertSucceeds(promoteBatch.commit());

  const promotedDb = testEnv.authenticatedContext(PROMOTED_ADMIN_UID, {
    email: "mustafabm216@gmail.com",
    email_verified: true,
  }).firestore();

  const seedBatch = promotedDb.batch();
  const courseRef = promotedDb.collection("courses").doc("course_drm_engineering");
  seedBatch.set(courseRef, {
    title: "DRM Media & Offline Vault Systems",
    subtitle: "Widevine CENC, hardware KeyStore licenses & protected Compose players",
    description: "Master encrypted video streaming.",
    category: "Security",
    level: "Advanced",
    coverKey: "security",
    instructorId: PROMOTED_ADMIN_UID,
    instructorName: "Mustafa Instructor",
    status: "published",
    drmProtected: true,
    lectureCount: 1,
    totalDurationSec: 734,
    createdAt: pastDate(1000),
    updatedAt: pastDate(1000),
  });
  seedBatch.set(courseRef.collection("lectures").doc("lec_drm_widevine"), {
    courseId: "course_drm_engineering",
    instructorId: PROMOTED_ADMIN_UID,
    courseStatus: "published",
    title: "1. Widevine DASH Protected Stream",
    summary: "MediaDrm session negotiation.",
    moduleTitle: "Module 1",
    orderIndex: 0,
    videoUrl: "https://storage.googleapis.com/wvmedia/cenc/h264/tears/tears.mpd",
    drmLicenseUrl: "https://proxy.uat.widevine.com/proxy?provider=widevine_test",
    drmScheme: "widevine",
    durationSec: 734,
    allowOfflineVault: true,
    createdAt: pastDate(1000),
    updatedAt: pastDate(1000),
  });
  seedBatch.set(promotedDb.collection("announcements").doc("ann_starter_welcome"), {
    title: "DRM Curriculum Now Live",
    message: "Starter courses ready.",
    courseId: "course_drm_engineering",
    courseTitle: "DRM Media & Offline Vault Systems",
    authorId: PROMOTED_ADMIN_UID,
    authorName: "Mustafa Instructor",
    priority: "normal",
    targetAudience: "all",
    published: true,
    createdAt: pastDate(1000),
    updatedAt: pastDate(1000),
  });
  await assertSucceeds(seedBatch.commit());
});

test("Enrollment control: approval mode blocks direct enrollment until instructor/admin approves", async () => {
  const ts = pastDate(20000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(INSTRUCTOR_UID).set({
      uid: INSTRUCTOR_UID,
      displayName: "Carol Instructor",
      role: "instructor",
      status: "active",
      notificationsEnabled: true,
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("courses").doc("course_approval").set({
      title: "VIP Speed Bootcamp",
      subtitle: "Guided cohort",
      description: "Requires instructor approval to join.",
      category: "Speed",
      level: "Intermediate",
      coverKey: "speed",
      instructorId: INSTRUCTOR_UID,
      instructorName: "Carol Instructor",
      status: "published",
      enrollmentMode: "approval",
      drmProtected: true,
      lectureCount: 1,
      totalDurationSec: 300,
      createdAt: ts,
      updatedAt: ts,
    });
  });

  const aliceDb = testEnv.authenticatedContext(STUDENT_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();
  const bobDb = testEnv.authenticatedContext(OTHER_STUDENT_UID, {
    email: "bob@example.com",
    email_verified: true,
  }).firestore();
  const carolDb = testEnv.authenticatedContext(INSTRUCTOR_UID).firestore();

  // Direct self-enrollment on approval-mode course must be rejected
  await assertFails(
    aliceDb.collection("users").doc(STUDENT_UID).collection("enrollments").doc("course_approval").set({
      userId: STUDENT_UID,
      courseId: "course_approval",
      courseTitle: "VIP Speed Bootcamp",
      completedLecturesCount: 0,
      totalLecturesCount: 1,
      progressPercent: 0,
      createdAt: pastDate(4000),
      updatedAt: pastDate(4000),
    })
  );

  // Student submits pending join request; creating pre-approved status must fail
  await assertFails(
    aliceDb.collection("courses").doc("course_approval").collection("enrollmentRequests").doc(STUDENT_UID).set({
      userId: STUDENT_UID,
      courseId: "course_approval",
      courseTitle: "VIP Speed Bootcamp",
      instructorId: INSTRUCTOR_UID,
      studentName: "Alice",
      studentEmail: "alice@example.com",
      status: "approved",
      createdAt: pastDate(4000),
      updatedAt: pastDate(4000),
    })
  );

  await assertSucceeds(
    aliceDb.collection("courses").doc("course_approval").collection("enrollmentRequests").doc(STUDENT_UID).set({
      userId: STUDENT_UID,
      courseId: "course_approval",
      courseTitle: "VIP Speed Bootcamp",
      instructorId: INSTRUCTOR_UID,
      studentName: "Alice",
      studentEmail: "alice@example.com",
      status: "pending",
      createdAt: pastDate(4000),
      updatedAt: pastDate(4000),
    })
  );

  // Another student cannot read or list requests on the course (protects student PII)
  await assertFails(
    bobDb.collection("courses").doc("course_approval").collection("enrollmentRequests").doc(STUDENT_UID).get()
  );
  await assertFails(
    bobDb.collection("courses").doc("course_approval").collection("enrollmentRequests")
      .where("instructorId", "==", INSTRUCTOR_UID).get()
  );

  // Reading own non-existent request doc returns cleanly without PERMISSION_DENIED
  await assertSucceeds(
    bobDb.collection("courses").doc("course_approval").collection("enrollmentRequests").doc(OTHER_STUDENT_UID).get()
  );

  // Instructor lists requests and atomically approves Alice + creates her enrollment
  await assertSucceeds(
    carolDb.collection("courses").doc("course_approval").collection("enrollmentRequests")
      .where("instructorId", "==", INSTRUCTOR_UID).get()
  );

  const approveBatch = carolDb.batch();
  approveBatch.update(
    carolDb.collection("courses").doc("course_approval").collection("enrollmentRequests").doc(STUDENT_UID),
    {
      status: "approved",
      updatedAt: pastDate(1000),
    }
  );
  approveBatch.set(
    carolDb.collection("users").doc(STUDENT_UID).collection("enrollments").doc("course_approval"),
    {
      userId: STUDENT_UID,
      courseId: "course_approval",
      courseTitle: "VIP Speed Bootcamp",
      completedLecturesCount: 0,
      totalLecturesCount: 1,
      progressPercent: 0,
      createdAt: pastDate(1000),
      updatedAt: pastDate(1000),
    }
  );
  await assertSucceeds(approveBatch.commit());

  // Instructor can update course details and switch enrollmentMode back to auto
  await assertSucceeds(
    carolDb.collection("courses").doc("course_approval").update({
      title: "Open Speed Bootcamp",
      enrollmentMode: "auto",
      updatedAt: pastDate(500),
    })
  );
});

test("Device management: users manage own devices and cross-user access is denied", async () => {
  const aliceDb = testEnv.authenticatedContext(STUDENT_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();
  const bobDb = testEnv.authenticatedContext(OTHER_STUDENT_UID, {
    email: "bob@example.com",
    email_verified: true,
  }).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();

  const ts = pastDate(5000);
  await assertSucceeds(
    aliceDb.collection("users").doc(STUDENT_UID).collection("devices").doc("dev_pixel_1").set({
      userId: STUDENT_UID,
      deviceId: "dev_pixel_1",
      deviceName: "Google Pixel 8",
      platform: "Android 15",
      createdAt: ts,
      lastActiveAt: ts,
    })
  );

  // Heartbeat update allowed for owner
  await assertSucceeds(
    aliceDb.collection("users").doc(STUDENT_UID).collection("devices").doc("dev_pixel_1").update({
      lastActiveAt: pastDate(1000),
    })
  );

  // Cross-user read/write/delete rejected
  await assertFails(bobDb.collection("users").doc(STUDENT_UID).collection("devices").get());
  await assertFails(
    bobDb.collection("users").doc(STUDENT_UID).collection("devices").doc("dev_bob").set({
      userId: STUDENT_UID,
      deviceId: "dev_bob",
      deviceName: "Spoof Phone",
      platform: "Android 15",
      createdAt: ts,
      lastActiveAt: ts,
    })
  );
  await assertFails(bobDb.collection("users").doc(STUDENT_UID).collection("devices").doc("dev_pixel_1").delete());

  // Admin can inspect and remove devices on a student account
  await assertSucceeds(adminDb.collection("users").doc(STUDENT_UID).collection("devices").get());
  await assertSucceeds(adminDb.collection("users").doc(STUDENT_UID).collection("devices").doc("dev_pixel_1").delete());
});

test("Admin user deletion: removes user profile, subcollections, and admin grant; blocks self-delete and student delete", async () => {
  const ts = pastDate(15000);
  const TARGET_UID = "student_to_remove";
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(ADMIN_UID).set({
      uid: ADMIN_UID,
      displayName: "Mustafa Admin",
      email: ADMIN_EMAIL,
      role: "admin",
      status: "active",
      notificationsEnabled: true,
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("users").doc(TARGET_UID).set({
      uid: TARGET_UID,
      displayName: "Target Student",
      email: "target@example.com",
      role: "student",
      status: "active",
      notificationsEnabled: true,
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("users").doc(TARGET_UID).collection("devices").doc("dev_1").set({
      userId: TARGET_UID,
      deviceId: "dev_1",
      deviceName: "Pixel 7",
      platform: "Android 14",
      createdAt: ts,
      lastActiveAt: ts,
    });
    await db.collection("users").doc(TARGET_UID).collection("enrollments").doc("course_1").set({
      userId: TARGET_UID,
      courseId: "course_1",
      courseTitle: "Home Row",
      completedLecturesCount: 0,
      totalLecturesCount: 2,
      progressPercent: 0,
      createdAt: ts,
      updatedAt: ts,
    });
  });

  const aliceDb = testEnv.authenticatedContext(STUDENT_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();

  // Student cannot delete another user
  await assertFails(aliceDb.collection("users").doc(TARGET_UID).delete());

  // Admin cannot self-delete
  await assertFails(adminDb.collection("users").doc(ADMIN_UID).delete());

  // Admin can batch delete user subcollections + user doc
  const batch = adminDb.batch();
  batch.delete(adminDb.collection("users").doc(TARGET_UID).collection("devices").doc("dev_1"));
  batch.delete(adminDb.collection("users").doc(TARGET_UID).collection("enrollments").doc("course_1"));
  batch.delete(adminDb.collection("users").doc(TARGET_UID));
  await assertSucceeds(batch.commit());
});



