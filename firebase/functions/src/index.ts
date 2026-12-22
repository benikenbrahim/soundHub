import { initializeApp } from "firebase-admin/app";
import { FieldValue, getFirestore } from "firebase-admin/firestore";
import { logger } from "firebase-functions";
import { onDocumentCreated } from "firebase-functions/v2/firestore";

const db = getFirestore(initializeApp());
const uuid = /^[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}$/;

const notices = {
  LicenseIssued: ["License issued", "Your license is ready."],
  PurchaseCompleted: ["Purchase completed", "Your purchase is complete. You can now listen to the track."],
  PaymentFailed: ["Payment failed", "Your payment was declined. Please try again."],
  PaymentRefunded: ["Payment refunded", "Your payment has been refunded."]
};

type Notice = keyof typeof notices;

// The Order bridge forwards LicenseIssued only after the Saga reaches COMPLETED.
function kinds(type: string): Notice[] {
  switch (type) {
    case "LicenseIssued": return ["LicenseIssued", "PurchaseCompleted"];
    case "PaymentFailed": return ["PaymentFailed"];
    case "PaymentRefunded": return ["PaymentRefunded"];
    default: return [];
  }
}

export const notifyPurchase = onDocumentCreated(
  { document: "purchaseEvents/{messageId}", region: "europe-west1", retry: true },
  async event => {
    const data = event.data?.data();
    if (!data) return;
    const { ownerUid, type, messageId, correlationId, orderId, trackId } = data;
    const types = kinds(type);
    if (data.version !== 1 || !types.length || messageId !== event.params.messageId ||
        correlationId !== orderId || ![messageId, orderId, trackId].every(
          id => typeof id === "string" && uuid.test(id)) ||
        typeof ownerUid !== "string" || !/^[!-~]{1,128}$/.test(ownerUid) ||
        ownerUid.includes("/") || ownerUid === "." || ownerUid === ".." || /^__.*__$/.test(ownerUid)) {
      logger.error("Invalid purchase event", { messageId: event.params.messageId });
      return;
    }

    const inbox = db.collection("profiles").doc(ownerUid).collection("notifications");
    const refs = types.map(kind => inbox.doc(messageId + "-" + kind));
    // A repeated trigger must preserve both the original timestamp and the user's read flag.
    await db.runTransaction(async transaction => {
      const existing = await transaction.getAll(...refs);
      types.forEach((kind, index) => {
        if (existing[index].exists) return;
        const [title, message] = notices[kind];
        transaction.create(refs[index], {
          title, message, type: kind, messageId, correlationId, orderId, trackId,
          read: false, createdAt: FieldValue.serverTimestamp()
        });
      });
    });
    logger.info("Purchase notifications processed", { messageId, correlationId, types });
  }
);
