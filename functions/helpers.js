"use strict";

const DATABASE_ID =
  process.env.FIRESTORE_DATABASE_ID ||
  "(default)";

const UPDATES_CHANNEL_ID = "repeateck_updates";

function shouldNotifyUserForAudience(userData, targetAudience, authorId) {
  if (!userData || typeof userData !== "object") return false;
  if (userData.status !== "active") return false;
  if (userData.notificationsEnabled !== true) return false;
  if (typeof userData.fcmToken !== "string" || userData.fcmToken.trim().length === 0) {
    return false;
  }
  if (authorId && userData.uid === authorId) return false;

  const audience = targetAudience || "all";
  if (audience === "all") return true;
  if (audience === "students") return userData.role === "student";
  if (audience === "instructors") {
    return userData.role === "instructor" || userData.role === "admin";
  }
  return false;
}

/**
 * Push targeting (22 Dec 2026): recipientIds snapshot wins when
 * present. Legacy announcements: a courseId limits push to students
 * enrolled in that course; otherwise audience role decides.
 */
function isAnnouncementRecipient(userData, announcement, enrolledStudentIds) {
  if (!announcement || typeof announcement !== "object") return false;
  if (Array.isArray(announcement.recipientIds)) {
    const uid = userData && userData.uid;
    if (!uid || !announcement.recipientIds.includes(uid)) return false;
    // Still respect active/notifications/token/sender checks.
    return shouldNotifyUserForAudience(userData, "all", announcement.authorId);
  }
  if (typeof announcement.courseId === "string" && announcement.courseId) {
    const uid = userData && userData.uid;
    if (!uid || !enrolledStudentIds || !enrolledStudentIds.has(uid)) return false;
    return shouldNotifyUserForAudience(userData, "students", announcement.authorId) ||
      (userData.role !== "student" &&
        shouldNotifyUserForAudience(userData, "all", announcement.authorId));
  }
  return shouldNotifyUserForAudience(
    userData, announcement.targetAudience, announcement.authorId);
}

function buildAnnouncementNotificationPayload(announcement, announcementId = "") {
  const safeTitle = String(announcement?.title || "Repeateck Lesson Update").slice(0, 120);
  const courseTitle = typeof announcement?.courseTitle === "string"
    ? announcement.courseTitle.trim()
    : "";
  const fullTitle = courseTitle ? `${courseTitle} • ${safeTitle}` : safeTitle;
  const body = String(
    announcement?.message || "Open Repeateck to view the latest typing lesson update."
  ).slice(0, 1000);
  const priority = announcement?.priority === "urgent" ? "urgent" : "normal";
  const courseId = typeof announcement?.courseId === "string" ? announcement.courseId : "";

  return {
    notification: {
      title: fullTitle,
      body,
    },
    data: {
      type: "announcement",
      announcementId: String(announcementId || ""),
      courseId,
      priority,
      title: fullTitle,
      body,
    },
    android: {
      priority: priority === "urgent" ? "high" : "normal",
      notification: {
        channelId: UPDATES_CHANNEL_ID,
        icon: "ic_notification_repeateck",
      },
    },
  };
}

function buildNewJoinRequestPayload(requestData, courseId = "") {
  const courseTitle = String(requestData?.courseTitle || "Typing Course").slice(0, 120);
  const studentName = String(requestData?.studentName || "A student").slice(0, 100);
  const title = `New Join Request • ${courseTitle}`;
  const body = `${studentName} requested to join ${courseTitle}. Open Repeateck to review.`;

  return {
    notification: { title, body },
    data: {
      type: "join_request_new",
      courseId: String(courseId || requestData?.courseId || ""),
      priority: "normal",
      title,
      body,
    },
    android: {
      priority: "high",
      notification: {
        channelId: UPDATES_CHANNEL_ID,
        icon: "ic_notification_repeateck",
      },
    },
  };
}

function buildEnrollmentDecisionPayload(beforeData, afterData, courseId = "") {
  if (!afterData || typeof afterData !== "object") return null;
  const prevStatus = beforeData?.status || "";
  const nextStatus = afterData.status || "";
  if (prevStatus === nextStatus) return null;
  if (nextStatus !== "approved" && nextStatus !== "rejected") return null;

  const courseTitle = String(afterData.courseTitle || "your course").slice(0, 120);
  const isApproved = nextStatus === "approved";
  const title = isApproved ? "Join Request Approved" : "Join Request Update";
  const body = isApproved
    ? `You are now approved to watch lessons in ${courseTitle}.`
    : `Your request to join ${courseTitle} was declined.`;

  return {
    notification: { title, body },
    data: {
      type: "join_request_decision",
      decision: nextStatus,
      courseId: String(courseId || afterData.courseId || ""),
      priority: "normal",
      title,
      body,
    },
    android: {
      priority: "high",
      notification: {
        channelId: UPDATES_CHANNEL_ID,
        icon: "ic_notification_repeateck",
      },
    },
  };
}

function chunkArray(items, size = 500) {
  if (!Array.isArray(items) || items.length === 0) return [];
  const step = Math.max(1, size);
  const out = [];
  for (let i = 0; i < items.length; i += step) {
    out.push(items.slice(i, i + step));
  }
  return out;
}

module.exports = {
  DATABASE_ID,
  UPDATES_CHANNEL_ID,
  shouldNotifyUserForAudience,
  isAnnouncementRecipient,
  buildAnnouncementNotificationPayload,
  buildNewJoinRequestPayload,
  buildEnrollmentDecisionPayload,
  chunkArray,
};
