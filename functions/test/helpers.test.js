"use strict";

const { test } = require("node:test");
const assert = require("node:assert/strict");
const {
  DATABASE_ID,
  UPDATES_CHANNEL_ID,
  shouldNotifyUserForAudience,
  isAnnouncementRecipient,
  buildAnnouncementNotificationPayload,
  buildNewJoinRequestPayload,
  buildEnrollmentDecisionPayload,
  chunkArray,
} = require("../helpers");

test("DATABASE_ID matches Repeateck default Firestore instance", () => {
  assert.equal(DATABASE_ID, "(default)");
  assert.equal(UPDATES_CHANNEL_ID, "repeateck_updates");
});

test("shouldNotifyUserForAudience respects status, notifications toggle, token, sender, and role", () => {
  const activeStudent = {
    uid: "stu_1",
    role: "student",
    status: "active",
    notificationsEnabled: true,
    fcmToken: "token_stu_1",
  };
  const instructor = {
    uid: "inst_1",
    role: "instructor",
    status: "active",
    notificationsEnabled: true,
    fcmToken: "token_inst_1",
  };
  const pausedStudent = {
    uid: "stu_2",
    role: "student",
    status: "suspended",
    notificationsEnabled: true,
    fcmToken: "token_stu_2",
  };
  const mutedStudent = {
    uid: "stu_3",
    role: "student",
    status: "active",
    notificationsEnabled: false,
    fcmToken: "token_stu_3",
  };

  assert.equal(shouldNotifyUserForAudience(activeStudent, "all", "inst_1"), true);
  assert.equal(shouldNotifyUserForAudience(activeStudent, "students", "inst_1"), true);
  assert.equal(shouldNotifyUserForAudience(activeStudent, "instructors", "inst_1"), false);
  assert.equal(shouldNotifyUserForAudience(instructor, "instructors", "admin_1"), true);
  assert.equal(shouldNotifyUserForAudience(instructor, "all", "inst_1"), false);
  assert.equal(shouldNotifyUserForAudience(pausedStudent, "all", "inst_1"), false);
  assert.equal(shouldNotifyUserForAudience(mutedStudent, "all", "inst_1"), false);
});

test("buildAnnouncementNotificationPayload configures repeateck_updates channel and priority", () => {
  const payload = buildAnnouncementNotificationPayload(
    {
      title: "Speed Drill 2 Live",
      message: "Practice 50 WPM today!",
      courseId: "course_typing_speed",
      courseTitle: "Speed Building",
      priority: "urgent",
    },
    "ann_42"
  );

  assert.equal(payload.notification.title, "Speed Building • Speed Drill 2 Live");
  assert.equal(payload.notification.body, "Practice 50 WPM today!");
  assert.equal(payload.android.priority, "high");
  assert.equal(payload.android.notification.channelId, "repeateck_updates");
  assert.equal(payload.data.announcementId, "ann_42");
  assert.equal(payload.data.priority, "urgent");
});

test("buildNewJoinRequestPayload and buildEnrollmentDecisionPayload generate correct notifications", () => {
  const newReq = buildNewJoinRequestPayload(
    {
      courseTitle: "VIP Typing Cohort",
      studentName: "Sara",
    },
    "course_vip"
  );
  assert.equal(newReq.notification.title, "New Join Request • VIP Typing Cohort");
  assert.ok(newReq.notification.body.includes("Sara"));

  assert.equal(
    buildEnrollmentDecisionPayload({ status: "pending" }, { status: "pending" }, "course_vip"),
    null
  );

  const approved = buildEnrollmentDecisionPayload(
    { status: "pending", courseTitle: "VIP Typing Cohort" },
    { status: "approved", courseTitle: "VIP Typing Cohort" },
    "course_vip"
  );
  assert.equal(approved.notification.title, "Join Request Approved");
  assert.equal(approved.data.decision, "approved");

  const rejected = buildEnrollmentDecisionPayload(
    { status: "pending", courseTitle: "VIP Typing Cohort" },
    { status: "rejected", courseTitle: "VIP Typing Cohort" },
    "course_vip"
  );
  assert.equal(rejected.notification.title, "Join Request Update");
  assert.equal(rejected.data.decision, "rejected");
});

test("chunkArray splits multicast targets into 500-item batches", () => {
  const list = Array.from({ length: 1201 }, (_, i) => i);
  const chunks = chunkArray(list, 500);
  assert.equal(chunks.length, 3);
  assert.equal(chunks[0].length, 500);
  assert.equal(chunks[1].length, 500);
  assert.equal(chunks[2].length, 201);
});

test("isAnnouncementRecipient honours recipientIds snapshot and legacy course enrollment", () => {
  const stu = { uid: "stu_1", role: "student", status: "active", notificationsEnabled: true, fcmToken: "t1" };
  const other = { uid: "stu_2", role: "student", status: "active", notificationsEnabled: true, fcmToken: "t2" };
  const inst = { uid: "inst_1", role: "instructor", status: "active", notificationsEnabled: true, fcmToken: "t3" };
  const snap = { authorId: "inst_1", targetAudience: "students", courseId: "c1", recipientIds: ["stu_1", "inst_1"] };
  assert.equal(isAnnouncementRecipient(stu, snap, null), true);
  assert.equal(isAnnouncementRecipient(other, snap, null), false);
  assert.equal(isAnnouncementRecipient(inst, snap, null), false); // author excluded from push
  const legacyCourse = { authorId: "inst_1", targetAudience: "all", courseId: "c1" };
  assert.equal(isAnnouncementRecipient(stu, legacyCourse, new Set(["stu_1"])), true);
  assert.equal(isAnnouncementRecipient(other, legacyCourse, new Set(["stu_1"])), false);
  const legacyAudience = { authorId: "admin_1", targetAudience: "instructors" };
  assert.equal(isAnnouncementRecipient(inst, legacyAudience, null), true);
  assert.equal(isAnnouncementRecipient(stu, legacyAudience, null), false);
});
