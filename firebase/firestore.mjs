import { documents, documentId, documentRoot } from "./firestore-config.mjs";

// Pass the session returned by signIn() or signUp() from email.mjs.
// Firestore checks the ID token against the UID in the path on every request.
export function firestoreFor({ localId, idToken }) {
  if (!idToken) throw new Error("Sign in before accessing Firestore");
  const profile = `${documents}/profiles/${encodeURIComponent(documentId(localId))}`;

  async function request(path, method = "GET", body) {
    const response = await fetch(profile + path, {
      method,
      headers: { Authorization: `Bearer ${idToken}`, "Content-Type": "application/json" },
      body: JSON.stringify(body)
    });
    if (!response.ok) {
      throw Object.assign(new Error(`Firestore request failed (HTTP ${response.status})`), {
        status: response.status
      });
    }
    return response.json();
  }

  async function getProfile() {
    try {
      const { fields } = await request("");
      return { displayName: fields.displayName.stringValue, bio: fields.bio?.stringValue ?? "" };
    } catch (error) {
      if (error.status === 404) return null;
      throw error;
    }
  }

  // A display name is required on first save. Later edits preserve omitted fields.
  async function saveProfile(changes) {
    const fields = {};
    const params = new URLSearchParams();
    for (const [key, value] of Object.entries(changes)) {
      if (!["displayName", "bio"].includes(key) || typeof value !== "string") {
        throw new TypeError("Only displayName and bio can be edited");
      }
      fields[key] = { stringValue: value.trim() };
      params.append("updateMask.fieldPaths", key);
    }
    if (!params.size) throw new TypeError("Provide a profile field");
    await request("?" + params, "PATCH", { fields });
  }

  async function listNotifications({ pageSize = 25, after } = {}) {
    if (!Number.isInteger(pageSize) || pageSize < 1 || pageSize > 100) {
      throw new RangeError("pageSize must be between 1 and 100");
    }
    // Break timestamp ties with the document ID so pagination never skips a sibling.
    const query = {
      from: [{ collectionId: "notifications" }],
      orderBy: ["createdAt", "__name__"].map(fieldPath => ({
        field: { fieldPath }, direction: "DESCENDING"
      })),
      limit: pageSize + 1
    };
    if (after) {
      const parent = `${documentRoot}/profiles/${localId}/notifications`;
      query.startAt = {
        before: false,
        values: [
          { timestampValue: after.createdAt },
          { referenceValue: parent + "/" + documentId(after.id) }
        ]
      };
    }
    const rows = await request(":runQuery", "POST", { structuredQuery: query });
    const results = rows.filter(row => row.document).map(({ document: { name, fields } }) => ({
      id: name.split("/").at(-1),
      title: fields.title.stringValue,
      message: fields.message.stringValue,
      createdAt: fields.createdAt.timestampValue,
      read: fields.read.booleanValue,
      type: fields.type?.stringValue,
      correlationId: fields.correlationId?.stringValue,
      messageId: fields.messageId?.stringValue,
      trackId: fields.trackId?.stringValue
    }));
    const notifications = results.slice(0, pageSize);
    const last = notifications.at(-1);
    const next = results.length > pageSize ? { id: last.id, createdAt: last.createdAt } : undefined;
    return { notifications, next };
  }

  async function setRead(id, read) {
    if (typeof read !== "boolean") throw new TypeError("read must be a boolean");
    const path = "/notifications/" + encodeURIComponent(documentId(id));
    await request(path + "?updateMask.fieldPaths=read&currentDocument.exists=true", "PATCH", {
      fields: { read: { booleanValue: read } }
    });
  }

  return { getProfile, saveProfile, listNotifications, setRead };
}
