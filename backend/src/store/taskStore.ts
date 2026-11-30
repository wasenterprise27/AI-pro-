import type { Firestore } from 'firebase-admin/firestore';

export type GeminiTaskType = 'BATCH' | 'VIDEO' | 'INTERACTION';
export type GeminiTaskStatus =
  | 'PENDING'
  | 'IN_PROGRESS'
  | 'REQUIRES_ACTION'
  | 'SUCCEEDED'
  | 'FAILED'
  | 'EXPIRED';

export interface GeminiTaskRecord {
  taskId: string;
  userId: string;
  taskType: GeminiTaskType;
  model: string;
  promptSummary: string;
  status: GeminiTaskStatus;
  externalResourceName?: string;
  outputUri?: string;
  resultSummary?: string;
  resultPayload?: Record<string, unknown>;
  errorMessage?: string;
  lastWebhookId?: string;
  lastEventType?: string;
  createdAtMs: number;
  updatedAtMs: number;
}

export interface WebhookEventUpdate {
  webhookId: string;
  eventType: string;
  verificationMethod: string;
  taskIdHint?: string;
  externalResourceName?: string;
  nextStatus: GeminiTaskStatus;
  outputUri?: string;
  resultSummary?: string;
  resultPayload?: Record<string, unknown>;
  errorMessage?: string;
  rawEventSummary?: Record<string, unknown>;
}

export interface WebhookApplyResult {
  duplicate: boolean;
  matchedTask: GeminiTaskRecord | null;
}

export interface TaskStore {
  createTask(task: GeminiTaskRecord): Promise<GeminiTaskRecord>;
  getTask(taskId: string): Promise<GeminiTaskRecord | null>;
  listUserTasks(userId: string, limit?: number): Promise<GeminiTaskRecord[]>;
  updateTask(taskId: string, patch: Partial<GeminiTaskRecord>): Promise<GeminiTaskRecord | null>;
  claimWebhookAndApplyUpdate(update: WebhookEventUpdate): Promise<WebhookApplyResult>;
}

const TERMINAL_STATUSES = new Set<GeminiTaskStatus>(['SUCCEEDED', 'FAILED', 'EXPIRED']);

function resolveNextStatus(current: GeminiTaskStatus | undefined, incoming: GeminiTaskStatus): GeminiTaskStatus {
  // Never downgrade an already terminal task if out-of-order pending notification arrives late
  if (current && TERMINAL_STATUSES.has(current) && !TERMINAL_STATUSES.has(incoming)) {
    return current;
  }
  return incoming;
}

export class InMemoryTaskStore implements TaskStore {
  private readonly tasks = new Map<string, GeminiTaskRecord>();
  private readonly externalRefToTaskId = new Map<string, string>();
  private readonly processedWebhooks = new Map<
    string,
    { webhookId: string; eventType: string; processedAtMs: number }
  >();

  public async createTask(task: GeminiTaskRecord): Promise<GeminiTaskRecord> {
    this.tasks.set(task.taskId, { ...task });
    if (task.externalResourceName) {
      this.externalRefToTaskId.set(task.externalResourceName, task.taskId);
    }
    return { ...task };
  }

  public async getTask(taskId: string): Promise<GeminiTaskRecord | null> {
    const found = this.tasks.get(taskId);
    return found ? { ...found } : null;
  }

  public async listUserTasks(userId: string, limit = 25): Promise<GeminiTaskRecord[]> {
    return Array.from(this.tasks.values())
      .filter((t) => t.userId === userId)
      .sort((a, b) => b.updatedAtMs - a.updatedAtMs)
      .slice(0, limit)
      .map((t) => ({ ...t }));
  }

  public async updateTask(
    taskId: string,
    patch: Partial<GeminiTaskRecord>
  ): Promise<GeminiTaskRecord | null> {
    const existing = this.tasks.get(taskId);
    if (!existing) return null;
    const updated: GeminiTaskRecord = {
      ...existing,
      ...patch,
      updatedAtMs: Date.now(),
    };
    this.tasks.set(taskId, updated);
    if (updated.externalResourceName) {
      this.externalRefToTaskId.set(updated.externalResourceName, taskId);
    }
    return { ...updated };
  }

  public async claimWebhookAndApplyUpdate(update: WebhookEventUpdate): Promise<WebhookApplyResult> {
    if (this.processedWebhooks.has(update.webhookId)) {
      const existingTask = await this.findTask(update.taskIdHint, update.externalResourceName);
      return { duplicate: true, matchedTask: existingTask };
    }

    const now = Date.now();
    this.processedWebhooks.set(update.webhookId, {
      webhookId: update.webhookId,
      eventType: update.eventType,
      processedAtMs: now,
    });

    const existingTask = await this.findTask(update.taskIdHint, update.externalResourceName);
    if (!existingTask) {
      return { duplicate: false, matchedTask: null };
    }

    const updated: GeminiTaskRecord = {
      ...existingTask,
      status: resolveNextStatus(existingTask.status, update.nextStatus),
      externalResourceName: update.externalResourceName ?? existingTask.externalResourceName,
      outputUri: update.outputUri ?? existingTask.outputUri,
      resultSummary: update.resultSummary ?? existingTask.resultSummary,
      resultPayload: update.resultPayload ?? existingTask.resultPayload,
      errorMessage: update.errorMessage ?? existingTask.errorMessage,
      lastWebhookId: update.webhookId,
      lastEventType: update.eventType,
      updatedAtMs: now,
    };
    this.tasks.set(updated.taskId, updated);
    if (updated.externalResourceName) {
      this.externalRefToTaskId.set(updated.externalResourceName, updated.taskId);
    }
    return { duplicate: false, matchedTask: { ...updated } };
  }

  private async findTask(
    taskIdHint?: string,
    externalResourceName?: string
  ): Promise<GeminiTaskRecord | null> {
    if (taskIdHint && this.tasks.has(taskIdHint)) {
      return { ...this.tasks.get(taskIdHint)! };
    }
    if (externalResourceName) {
      const mappedId = this.externalRefToTaskId.get(externalResourceName);
      if (mappedId && this.tasks.has(mappedId)) {
        return { ...this.tasks.get(mappedId)! };
      }
    }
    return null;
  }
}

export class FirestoreTaskStore implements TaskStore {
  private readonly db: Firestore;

  constructor(db: Firestore) {
    this.db = db;
  }

  public async createTask(task: GeminiTaskRecord): Promise<GeminiTaskRecord> {
    const batch = this.db.batch();
    const globalRef = this.db.collection('gemini_tasks').doc(task.taskId);
    const userRef = this.db
      .collection('users')
      .doc(task.userId)
      .collection('gemini_tasks')
      .doc(task.taskId);

    batch.set(globalRef, task);
    batch.set(userRef, task);
    await batch.commit();
    return task;
  }

  public async getTask(taskId: string): Promise<GeminiTaskRecord | null> {
    const snap = await this.db.collection('gemini_tasks').doc(taskId).get();
    if (!snap.exists) return null;
    return snap.data() as GeminiTaskRecord;
  }

  public async listUserTasks(userId: string, limit = 25): Promise<GeminiTaskRecord[]> {
    const snap = await this.db
      .collection('users')
      .doc(userId)
      .collection('gemini_tasks')
      .orderBy('updatedAtMs', 'desc')
      .limit(limit)
      .get();

    return snap.docs.map((doc) => doc.data() as GeminiTaskRecord);
  }

  public async updateTask(
    taskId: string,
    patch: Partial<GeminiTaskRecord>
  ): Promise<GeminiTaskRecord | null> {
    const existing = await this.getTask(taskId);
    if (!existing) return null;

    const updated: GeminiTaskRecord = {
      ...existing,
      ...patch,
      updatedAtMs: Date.now(),
    };

    const batch = this.db.batch();
    batch.set(this.db.collection('gemini_tasks').doc(taskId), updated, { merge: true });
    batch.set(
      this.db.collection('users').doc(updated.userId).collection('gemini_tasks').doc(taskId),
      updated,
      { merge: true }
    );
    await batch.commit();
    return updated;
  }

  public async claimWebhookAndApplyUpdate(update: WebhookEventUpdate): Promise<WebhookApplyResult> {
    const safeWebhookDocId = encodeURIComponent(update.webhookId);
    const webhookRef = this.db.collection('processed_webhooks').doc(safeWebhookDocId);

    // Pre-resolve taskId by externalResourceName if taskIdHint wasn't provided
    let resolvedTaskId = update.taskIdHint;
    if (!resolvedTaskId && update.externalResourceName) {
      const q = await this.db
        .collection('gemini_tasks')
        .where('externalResourceName', '==', update.externalResourceName)
        .limit(1)
        .get();
      if (!q.empty) {
        resolvedTaskId = q.docs[0]!.id;
      }
    }

    return this.db.runTransaction(async (tx) => {
      const webhookSnap = await tx.get(webhookRef);
      if (webhookSnap.exists) {
        let existingTask: GeminiTaskRecord | null = null;
        if (resolvedTaskId) {
          const taskSnap = await tx.get(this.db.collection('gemini_tasks').doc(resolvedTaskId));
          if (taskSnap.exists) {
            existingTask = taskSnap.data() as GeminiTaskRecord;
          }
        }
        return { duplicate: true, matchedTask: existingTask };
      }

      const now = Date.now();
      let matchedTask: GeminiTaskRecord | null = null;

      if (resolvedTaskId) {
        const globalRef = this.db.collection('gemini_tasks').doc(resolvedTaskId);
        const taskSnap = await tx.get(globalRef);
        if (taskSnap.exists) {
          const current = taskSnap.data() as GeminiTaskRecord;
          matchedTask = {
            ...current,
            status: resolveNextStatus(current.status, update.nextStatus),
            externalResourceName: update.externalResourceName ?? current.externalResourceName,
            outputUri: update.outputUri ?? current.outputUri,
            resultSummary: update.resultSummary ?? current.resultSummary,
            resultPayload: update.resultPayload ?? current.resultPayload,
            errorMessage: update.errorMessage ?? current.errorMessage,
            lastWebhookId: update.webhookId,
            lastEventType: update.eventType,
            updatedAtMs: now,
          };

          const userRef = this.db
            .collection('users')
            .doc(matchedTask.userId)
            .collection('gemini_tasks')
            .doc(matchedTask.taskId);

          tx.set(globalRef, matchedTask, { merge: true });
          tx.set(userRef, matchedTask, { merge: true });
        }
      }

      tx.set(webhookRef, {
        webhookId: update.webhookId,
        eventType: update.eventType,
        verificationMethod: update.verificationMethod,
        taskId: matchedTask?.taskId ?? resolvedTaskId ?? null,
        externalResourceName: update.externalResourceName ?? null,
        receivedAtMs: now,
        // Retain idempotency marker well past Gemini's 24h retry window (7 days)
        expiresAtMs: now + 7 * 24 * 60 * 60 * 1000,
      });

      return { duplicate: false, matchedTask };
    });
  }
}
