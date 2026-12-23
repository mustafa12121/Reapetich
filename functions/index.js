"use strict";

const { initializeApp } = require("firebase-admin/app");
const { getAuth } = require("firebase-admin/auth");
const { getFirestore, FieldValue } = require("firebase-admin/firestore");
const { getMessaging } = require("firebase-admin/messaging");
const { logger } = require("firebase-functions");
const {
  onDocumentCreated,
  onDocumentUpdated,
  onDocumentDeleted,
} = require("firebase-functions/v2/firestore");
const {
  DATABASE_ID,
  isAnnouncementRecipient,
  buildAnnouncementNotificationPayload,
  buildNewJoinRequestPayload,
  buildEnrollmentDecisionPayload,
  chunkArray,
} = require("./helpers");

initializeApp();

const REGION = "us-central1";

function getAppFirestore() {
  return getFirestore(DATABASE_ID);
}

async function pruneDeadToken(db, userId, errCode) {
  if (
    errCode === "messaging/registration-token-not-registered" ||
    errCode === "messaging/invalid-registration-token"
  ) {
    await db.collection("users").doc(userId).update({
      fcmToken: FieldValue.delete(),
      updatedAt: FieldValue.serverTimestamp(),
    });
  }
}

exports.sendAnnouncementPush = onDocumentCreated(
  {
    document: "announcements/{announcementId}",
    database: DATABASE_ID,
    region: REGION,
  },
  async (event) => {
    const snap = event.data;
    if (!snap) return;

    const announcement = snap.data();
    if (!announcement || announcement.published !== true) return;

    const db = getAppFirestore();
    const usersSnap = await db
      .collection("users")
      .where("status", "==", "active")
      .where("notificationsEnabled", "==", true)
      .get();

    // Legacy course announcements (no recipientIds snapshot): push
    // only to students enrolled in that course.
    let enrolledStudentIds = null;
    if (!Array.isArray(announcement.recipientIds) &&
        typeof announcement.courseId === "string" && announcement.courseId) {
      const enrolledSnap = await db.collectionGroup("enrollments")
        .where("courseId", "==", announcement.courseId).get();
      enrolledStudentIds = new Set(
        enrolledSnap.docs.map((d) => d.data().userId).filter(Boolean));
    }

    const targets = [];
    for (const doc of usersSnap.docs) {
      const userData = { ...doc.data(), uid: doc.data().uid || doc.id };
      if (isAnnouncementRecipient(userData, announcement, enrolledStudentIds)) {
        targets.push({ uid: doc.id, token: userData.fcmToken.trim() });
      }
    }

    if (targets.length === 0) {
      logger.info("No active FCM recipients matched announcement audience", {
        announcementId: event.params.announcementId,
      });
      return;
    }

    const basePayload = buildAnnouncementNotificationPayload(
      announcement,
      event.params.announcementId
    );
    const messaging = getMessaging();

    for (const batchTargets of chunkArray(targets, 500)) {
      const response = await messaging.sendEachForMulticast({
        tokens: batchTargets.map((t) => t.token),
        ...basePayload,
      });

      const cleanupTasks = [];
      response.responses.forEach((res, idx) => {
        if (!res.success && res.error) {
          cleanupTasks.push(pruneDeadToken(db, batchTargets[idx].uid, res.error.code));
        }
      });
      if (cleanupTasks.length > 0) {
        await Promise.allSettled(cleanupTasks);
      }
    }
  }
);

exports.notifyInstructorOnJoinRequest = onDocumentCreated(
  {
    document: "courses/{courseId}/enrollmentRequests/{studentId}",
    database: DATABASE_ID,
    region: REGION,
  },
  async (event) => {
    const snap = event.data;
    if (!snap) return;

    const requestData = snap.data();
    if (!requestData || requestData.status !== "pending" || !requestData.instructorId) {
      return;
    }

    const db = getAppFirestore();
    const instructorDoc = await db
      .collection("users")
      .doc(requestData.instructorId)
      .get();
    if (!instructorDoc.exists) return;

    const instructor = instructorDoc.data();
    if (
      !instructor ||
      instructor.status !== "active" ||
      instructor.notificationsEnabled !== true ||
      typeof instructor.fcmToken !== "string" ||
      !instructor.fcmToken.trim()
    ) {
      return;
    }

    const payload = buildNewJoinRequestPayload(requestData, event.params.courseId);
    try {
      await getMessaging().send({
        token: instructor.fcmToken.trim(),
        ...payload,
      });
    } catch (err) {
      await pruneDeadToken(db, instructorDoc.id, err?.code);
    }
  }
);

exports.notifyStudentOnEnrollmentDecision = onDocumentUpdated(
  {
    document: "courses/{courseId}/enrollmentRequests/{studentId}",
    database: DATABASE_ID,
    region: REGION,
  },
  async (event) => {
    const beforeData = event.data?.before?.data();
    const afterData = event.data?.after?.data();
    const payload = buildEnrollmentDecisionPayload(
      beforeData,
      afterData,
      event.params.courseId
    );
    if (!payload) return;

    const db = getAppFirestore();
    const studentDoc = await db.collection("users").doc(event.params.studentId).get();
    if (!studentDoc.exists) return;

    const student = studentDoc.data();
    if (
      !student ||
      student.status !== "active" ||
      student.notificationsEnabled !== true ||
      typeof student.fcmToken !== "string" ||
      !student.fcmToken.trim()
    ) {
      return;
    }

    try {
      await getMessaging().send({
        token: student.fcmToken.trim(),
        ...payload,
      });
    } catch (err) {
      await pruneDeadToken(db, studentDoc.id, err?.code);
    }
  }
);

exports.cleanupDeletedAuthUser = onDocumentDeleted(
  {
    document: "users/{userId}",
    database: DATABASE_ID,
    region: REGION,
  },
  async (event) => {
    const uid = event.params.userId;
    if (!uid) return;
    try {
      await getAuth().deleteUser(uid);
      logger.info("Deleted Firebase Auth user after Firestore deletion", { uid });
    } catch (err) {
      if (err?.code === "auth/user-not-found") {
        return;
      }
      logger.error("Failed to delete Firebase Auth user", { uid, error: err?.message });
    }
  }
);
