import * as admin from 'firebase-admin';
import {
  ProviderConfigRecord,
  ProviderSecretRecord,
  ProviderUsageStat,
  ReportedContentRecord,
  VideoFolder,
  VideoJob,
  VideoProject,
  VideoStoryboard,
} from './types';

export interface VideoStudioStore {
  getProviderConfig(providerId: string): Promise<ProviderConfigRecord | null>;
  listProviderConfigs(): Promise<ProviderConfigRecord[]>;
  saveProviderConfig(record: ProviderConfigRecord): Promise<void>;

  getProviderSecret(providerId: string): Promise<ProviderSecretRecord | null>;
  saveProviderSecret(record: ProviderSecretRecord): Promise<void>;

  incrementProviderUsage(params: {
    providerId: string;
    dateKey: string;
    jobsCreated?: number;
    jobsSucceeded?: number;
    jobsFailed?: number;
    creditsSettled?: number;
    creditsRefunded?: number;
    nowMs: number;
  }): Promise<void>;
  listProviderUsage(limit?: number): Promise<ProviderUsageStat[]>;

  saveStoryboard(storyboard: VideoStoryboard): Promise<void>;
  getStoryboard(storyboardId: string): Promise<VideoStoryboard | null>;
  listStoryboards(userId: string, limit?: number): Promise<VideoStoryboard[]>;

  saveVideoJob(job: VideoJob): Promise<void>;
  getVideoJob(jobId: string): Promise<VideoJob | null>;
  getVideoJobByIdempotencyKey(userId: string, idempotencyKey: string): Promise<VideoJob | null>;
  listVideoJobs(userId?: string, limit?: number): Promise<VideoJob[]>;

  saveProject(project: VideoProject): Promise<void>;
  getProject(projectId: string): Promise<VideoProject | null>;
  listProjects(userId: string, limit?: number): Promise<VideoProject[]>;
  deleteProject(projectId: string): Promise<void>;

  saveFolder(folder: VideoFolder): Promise<void>;
  getFolder(folderId: string): Promise<VideoFolder | null>;
  listFolders(userId: string, limit?: number): Promise<VideoFolder[]>;
  deleteFolder(folderId: string): Promise<void>;

  saveReportedContent(report: ReportedContentRecord): Promise<void>;
  getReportedContent(reportId: string): Promise<ReportedContentRecord | null>;
  listReportedContent(limit?: number): Promise<ReportedContentRecord[]>;
}

export class FirestoreVideoStudioStore implements VideoStudioStore {
  constructor(private readonly db: admin.firestore.Firestore) {}

  async getProviderConfig(providerId: string): Promise<ProviderConfigRecord | null> {
    const snap = await this.db.collection('video_provider_configs').doc(providerId).get();
    return snap.exists ? (snap.data() as ProviderConfigRecord) : null;
  }

  async listProviderConfigs(): Promise<ProviderConfigRecord[]> {
    const snap = await this.db.collection('video_provider_configs').get();
    return snap.docs.map((d) => d.data() as ProviderConfigRecord);
  }

  async saveProviderConfig(record: ProviderConfigRecord): Promise<void> {
    await this.db
      .collection('video_provider_configs')
      .doc(record.providerId)
      .set(record, { merge: true });
  }

  async getProviderSecret(providerId: string): Promise<ProviderSecretRecord | null> {
    const snap = await this.db.collection('video_provider_secrets').doc(providerId).get();
    return snap.exists ? (snap.data() as ProviderSecretRecord) : null;
  }

  async saveProviderSecret(record: ProviderSecretRecord): Promise<void> {
    await this.db
      .collection('video_provider_secrets')
      .doc(record.providerId)
      .set(record, { merge: true });
  }

  async incrementProviderUsage(params: {
    providerId: string;
    dateKey: string;
    jobsCreated?: number;
    jobsSucceeded?: number;
    jobsFailed?: number;
    creditsSettled?: number;
    creditsRefunded?: number;
    nowMs: number;
  }): Promise<void> {
    const statId = `${params.providerId}_${params.dateKey}`;
    const ref = this.db.collection('video_provider_usage').doc(statId);
    await this.db.runTransaction(async (trx) => {
      const snap = await trx.get(ref);
      const current = snap.exists
        ? (snap.data() as ProviderUsageStat)
        : {
            statId,
            providerId: params.providerId,
            dateKey: params.dateKey,
            jobsCreated: 0,
            jobsSucceeded: 0,
            jobsFailed: 0,
            creditsSettled: 0,
            creditsRefunded: 0,
            updatedAtMs: params.nowMs,
          };
      trx.set(ref, {
        ...current,
        jobsCreated: current.jobsCreated + (params.jobsCreated ?? 0),
        jobsSucceeded: current.jobsSucceeded + (params.jobsSucceeded ?? 0),
        jobsFailed: current.jobsFailed + (params.jobsFailed ?? 0),
        creditsSettled: current.creditsSettled + (params.creditsSettled ?? 0),
        creditsRefunded: current.creditsRefunded + (params.creditsRefunded ?? 0),
        updatedAtMs: params.nowMs,
      } satisfies ProviderUsageStat);
    });
  }

  async listProviderUsage(limit = 30): Promise<ProviderUsageStat[]> {
    const snap = await this.db
      .collection('video_provider_usage')
      .orderBy('updatedAtMs', 'desc')
      .limit(limit)
      .get();
    return snap.docs.map((d) => d.data() as ProviderUsageStat);
  }

  async saveStoryboard(storyboard: VideoStoryboard): Promise<void> {
    await this.db
      .collection('video_storyboards')
      .doc(storyboard.storyboardId)
      .set(storyboard, { merge: true });
  }

  async getStoryboard(storyboardId: string): Promise<VideoStoryboard | null> {
    const snap = await this.db.collection('video_storyboards').doc(storyboardId).get();
    return snap.exists ? (snap.data() as VideoStoryboard) : null;
  }

  async listStoryboards(userId: string, limit = 30): Promise<VideoStoryboard[]> {
    const snap = await this.db
      .collection('video_storyboards')
      .where('userId', '==', userId)
      .orderBy('updatedAtMs', 'desc')
      .limit(limit)
      .get();
    return snap.docs.map((d) => d.data() as VideoStoryboard);
  }

  async saveVideoJob(job: VideoJob): Promise<void> {
    await this.db.collection('video_jobs').doc(job.jobId).set(job, { merge: true });
  }

  async getVideoJob(jobId: string): Promise<VideoJob | null> {
    const snap = await this.db.collection('video_jobs').doc(jobId).get();
    return snap.exists ? (snap.data() as VideoJob) : null;
  }

  async getVideoJobByIdempotencyKey(userId: string, idempotencyKey: string): Promise<VideoJob | null> {
    const resSnap = await this.db
      .collection('video_credit_reservations')
      .doc(`${userId}_${idempotencyKey}`)
      .get();
    if (!resSnap.exists) return null;
    const jobId = (resSnap.data() as { jobId?: string })?.jobId;
    if (!jobId) return null;
    return this.getVideoJob(jobId);
  }

  async listVideoJobs(userId?: string, limit = 50): Promise<VideoJob[]> {
    const base = userId
      ? this.db.collection('video_jobs').where('userId', '==', userId)
      : this.db.collection('video_jobs');
    const snap = await base.orderBy('createdAtMs', 'desc').limit(limit).get();
    return snap.docs.map((d) => d.data() as VideoJob);
  }

  async saveProject(project: VideoProject): Promise<void> {
    await this.db.collection('video_projects').doc(project.projectId).set(project, { merge: true });
  }

  async getProject(projectId: string): Promise<VideoProject | null> {
    const snap = await this.db.collection('video_projects').doc(projectId).get();
    return snap.exists ? (snap.data() as VideoProject) : null;
  }

  async listProjects(userId: string, limit = 50): Promise<VideoProject[]> {
    const snap = await this.db
      .collection('video_projects')
      .where('userId', '==', userId)
      .orderBy('updatedAtMs', 'desc')
      .limit(limit)
      .get();
    return snap.docs.map((d) => d.data() as VideoProject);
  }

  async deleteProject(projectId: string): Promise<void> {
    await this.db.collection('video_projects').doc(projectId).delete();
  }

  async saveFolder(folder: VideoFolder): Promise<void> {
    await this.db.collection('video_folders').doc(folder.folderId).set(folder, { merge: true });
  }

  async getFolder(folderId: string): Promise<VideoFolder | null> {
    const snap = await this.db.collection('video_folders').doc(folderId).get();
    return snap.exists ? (snap.data() as VideoFolder) : null;
  }

  async listFolders(userId: string, limit = 30): Promise<VideoFolder[]> {
    const snap = await this.db
      .collection('video_folders')
      .where('userId', '==', userId)
      .orderBy('createdAtMs', 'desc')
      .limit(limit)
      .get();
    return snap.docs.map((d) => d.data() as VideoFolder);
  }

  async deleteFolder(folderId: string): Promise<void> {
    await this.db.collection('video_folders').doc(folderId).delete();
  }

  async saveReportedContent(report: ReportedContentRecord): Promise<void> {
    await this.db
      .collection('video_reported_content')
      .doc(report.reportId)
      .set(report, { merge: true });
  }

  async getReportedContent(reportId: string): Promise<ReportedContentRecord | null> {
    const snap = await this.db.collection('video_reported_content').doc(reportId).get();
    return snap.exists ? (snap.data() as ReportedContentRecord) : null;
  }

  async listReportedContent(limit = 50): Promise<ReportedContentRecord[]> {
    const snap = await this.db
      .collection('video_reported_content')
      .orderBy('createdAtMs', 'desc')
      .limit(limit)
      .get();
    return snap.docs.map((d) => d.data() as ReportedContentRecord);
  }
}

export class InMemoryVideoStudioStore implements VideoStudioStore {
  private providerConfigs = new Map<string, ProviderConfigRecord>();
  private providerSecrets = new Map<string, ProviderSecretRecord>();
  private providerUsage = new Map<string, ProviderUsageStat>();
  private storyboards = new Map<string, VideoStoryboard>();
  private jobs = new Map<string, VideoJob>();
  private projects = new Map<string, VideoProject>();
  private folders = new Map<string, VideoFolder>();
  private reports = new Map<string, ReportedContentRecord>();

  async getProviderConfig(providerId: string): Promise<ProviderConfigRecord | null> {
    const r = this.providerConfigs.get(providerId);
    return r ? { ...r } : null;
  }

  async listProviderConfigs(): Promise<ProviderConfigRecord[]> {
    return Array.from(this.providerConfigs.values()).map((v) => ({ ...v }));
  }

  async saveProviderConfig(record: ProviderConfigRecord): Promise<void> {
    this.providerConfigs.set(record.providerId, { ...record });
  }

  async getProviderSecret(providerId: string): Promise<ProviderSecretRecord | null> {
    const r = this.providerSecrets.get(providerId);
    return r ? { ...r } : null;
  }

  async saveProviderSecret(record: ProviderSecretRecord): Promise<void> {
    this.providerSecrets.set(record.providerId, { ...record });
  }

  async incrementProviderUsage(params: {
    providerId: string;
    dateKey: string;
    jobsCreated?: number;
    jobsSucceeded?: number;
    jobsFailed?: number;
    creditsSettled?: number;
    creditsRefunded?: number;
    nowMs: number;
  }): Promise<void> {
    const statId = `${params.providerId}_${params.dateKey}`;
    const current = this.providerUsage.get(statId) ?? {
      statId,
      providerId: params.providerId,
      dateKey: params.dateKey,
      jobsCreated: 0,
      jobsSucceeded: 0,
      jobsFailed: 0,
      creditsSettled: 0,
      creditsRefunded: 0,
      updatedAtMs: params.nowMs,
    };
    this.providerUsage.set(statId, {
      ...current,
      jobsCreated: current.jobsCreated + (params.jobsCreated ?? 0),
      jobsSucceeded: current.jobsSucceeded + (params.jobsSucceeded ?? 0),
      jobsFailed: current.jobsFailed + (params.jobsFailed ?? 0),
      creditsSettled: current.creditsSettled + (params.creditsSettled ?? 0),
      creditsRefunded: current.creditsRefunded + (params.creditsRefunded ?? 0),
      updatedAtMs: params.nowMs,
    });
  }

  async listProviderUsage(limit = 30): Promise<ProviderUsageStat[]> {
    return Array.from(this.providerUsage.values())
      .sort((a, b) => b.updatedAtMs - a.updatedAtMs)
      .slice(0, limit)
      .map((s) => ({ ...s }));
  }

  async saveStoryboard(storyboard: VideoStoryboard): Promise<void> {
    this.storyboards.set(storyboard.storyboardId, structuredClone(storyboard));
  }

  async getStoryboard(storyboardId: string): Promise<VideoStoryboard | null> {
    const s = this.storyboards.get(storyboardId);
    return s ? structuredClone(s) : null;
  }

  async listStoryboards(userId: string, limit = 30): Promise<VideoStoryboard[]> {
    return Array.from(this.storyboards.values())
      .filter((s) => s.userId === userId)
      .sort((a, b) => b.updatedAtMs - a.updatedAtMs)
      .slice(0, limit)
      .map((s) => structuredClone(s));
  }

  async saveVideoJob(job: VideoJob): Promise<void> {
    this.jobs.set(job.jobId, { ...job });
  }

  async getVideoJob(jobId: string): Promise<VideoJob | null> {
    const j = this.jobs.get(jobId);
    return j ? { ...j } : null;
  }

  async getVideoJobByIdempotencyKey(userId: string, idempotencyKey: string): Promise<VideoJob | null> {
    for (const j of this.jobs.values()) {
      if (j.userId === userId && j.idempotencyKey === idempotencyKey) {
        return { ...j };
      }
    }
    return null;
  }

  async listVideoJobs(userId?: string, limit = 50): Promise<VideoJob[]> {
    return Array.from(this.jobs.values())
      .filter((j) => !userId || j.userId === userId)
      .sort((a, b) => b.createdAtMs - a.createdAtMs)
      .slice(0, limit)
      .map((j) => ({ ...j }));
  }

  async saveProject(project: VideoProject): Promise<void> {
    this.projects.set(project.projectId, { ...project, tags: [...project.tags] });
  }

  async getProject(projectId: string): Promise<VideoProject | null> {
    const p = this.projects.get(projectId);
    return p ? { ...p, tags: [...p.tags] } : null;
  }

  async listProjects(userId: string, limit = 50): Promise<VideoProject[]> {
    return Array.from(this.projects.values())
      .filter((p) => p.userId === userId)
      .sort((a, b) => b.updatedAtMs - a.updatedAtMs)
      .slice(0, limit)
      .map((p) => ({ ...p, tags: [...p.tags] }));
  }

  async deleteProject(projectId: string): Promise<void> {
    this.projects.delete(projectId);
  }

  async saveFolder(folder: VideoFolder): Promise<void> {
    this.folders.set(folder.folderId, { ...folder });
  }

  async getFolder(folderId: string): Promise<VideoFolder | null> {
    const f = this.folders.get(folderId);
    return f ? { ...f } : null;
  }

  async listFolders(userId: string, limit = 30): Promise<VideoFolder[]> {
    return Array.from(this.folders.values())
      .filter((f) => f.userId === userId)
      .sort((a, b) => b.createdAtMs - a.createdAtMs)
      .slice(0, limit)
      .map((f) => ({ ...f }));
  }

  async deleteFolder(folderId: string): Promise<void> {
    this.folders.delete(folderId);
  }

  async saveReportedContent(report: ReportedContentRecord): Promise<void> {
    this.reports.set(report.reportId, { ...report });
  }

  async getReportedContent(reportId: string): Promise<ReportedContentRecord | null> {
    const r = this.reports.get(reportId);
    return r ? { ...r } : null;
  }

  async listReportedContent(limit = 50): Promise<ReportedContentRecord[]> {
    return Array.from(this.reports.values())
      .sort((a, b) => b.createdAtMs - a.createdAtMs)
      .slice(0, limit)
      .map((r) => ({ ...r }));
  }
}
