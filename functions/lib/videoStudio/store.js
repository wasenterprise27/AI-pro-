"use strict";
Object.defineProperty(exports, "__esModule", { value: true });
exports.InMemoryVideoStudioStore = exports.FirestoreVideoStudioStore = void 0;
class FirestoreVideoStudioStore {
    constructor(db) {
        this.db = db;
    }
    async getProviderConfig(providerId) {
        const snap = await this.db.collection('video_provider_configs').doc(providerId).get();
        return snap.exists ? snap.data() : null;
    }
    async listProviderConfigs() {
        const snap = await this.db.collection('video_provider_configs').get();
        return snap.docs.map((d) => d.data());
    }
    async saveProviderConfig(record) {
        await this.db
            .collection('video_provider_configs')
            .doc(record.providerId)
            .set(record, { merge: true });
    }
    async getProviderSecret(providerId) {
        const snap = await this.db.collection('video_provider_secrets').doc(providerId).get();
        return snap.exists ? snap.data() : null;
    }
    async saveProviderSecret(record) {
        await this.db
            .collection('video_provider_secrets')
            .doc(record.providerId)
            .set(record, { merge: true });
    }
    async incrementProviderUsage(params) {
        const statId = `${params.providerId}_${params.dateKey}`;
        const ref = this.db.collection('video_provider_usage').doc(statId);
        await this.db.runTransaction(async (trx) => {
            const snap = await trx.get(ref);
            const current = snap.exists
                ? snap.data()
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
            });
        });
    }
    async listProviderUsage(limit = 30) {
        const snap = await this.db
            .collection('video_provider_usage')
            .orderBy('updatedAtMs', 'desc')
            .limit(limit)
            .get();
        return snap.docs.map((d) => d.data());
    }
    async saveStoryboard(storyboard) {
        await this.db
            .collection('video_storyboards')
            .doc(storyboard.storyboardId)
            .set(storyboard, { merge: true });
    }
    async getStoryboard(storyboardId) {
        const snap = await this.db.collection('video_storyboards').doc(storyboardId).get();
        return snap.exists ? snap.data() : null;
    }
    async listStoryboards(userId, limit = 30) {
        const snap = await this.db
            .collection('video_storyboards')
            .where('userId', '==', userId)
            .orderBy('updatedAtMs', 'desc')
            .limit(limit)
            .get();
        return snap.docs.map((d) => d.data());
    }
    async saveVideoJob(job) {
        await this.db.collection('video_jobs').doc(job.jobId).set(job, { merge: true });
    }
    async getVideoJob(jobId) {
        const snap = await this.db.collection('video_jobs').doc(jobId).get();
        return snap.exists ? snap.data() : null;
    }
    async getVideoJobByIdempotencyKey(userId, idempotencyKey) {
        const resSnap = await this.db
            .collection('video_credit_reservations')
            .doc(`${userId}_${idempotencyKey}`)
            .get();
        if (!resSnap.exists)
            return null;
        const jobId = resSnap.data()?.jobId;
        if (!jobId)
            return null;
        return this.getVideoJob(jobId);
    }
    async listVideoJobs(userId, limit = 50) {
        const base = userId
            ? this.db.collection('video_jobs').where('userId', '==', userId)
            : this.db.collection('video_jobs');
        const snap = await base.orderBy('createdAtMs', 'desc').limit(limit).get();
        return snap.docs.map((d) => d.data());
    }
    async saveProject(project) {
        await this.db.collection('video_projects').doc(project.projectId).set(project, { merge: true });
    }
    async getProject(projectId) {
        const snap = await this.db.collection('video_projects').doc(projectId).get();
        return snap.exists ? snap.data() : null;
    }
    async listProjects(userId, limit = 50) {
        const snap = await this.db
            .collection('video_projects')
            .where('userId', '==', userId)
            .orderBy('updatedAtMs', 'desc')
            .limit(limit)
            .get();
        return snap.docs.map((d) => d.data());
    }
    async deleteProject(projectId) {
        await this.db.collection('video_projects').doc(projectId).delete();
    }
    async saveFolder(folder) {
        await this.db.collection('video_folders').doc(folder.folderId).set(folder, { merge: true });
    }
    async getFolder(folderId) {
        const snap = await this.db.collection('video_folders').doc(folderId).get();
        return snap.exists ? snap.data() : null;
    }
    async listFolders(userId, limit = 30) {
        const snap = await this.db
            .collection('video_folders')
            .where('userId', '==', userId)
            .orderBy('createdAtMs', 'desc')
            .limit(limit)
            .get();
        return snap.docs.map((d) => d.data());
    }
    async deleteFolder(folderId) {
        await this.db.collection('video_folders').doc(folderId).delete();
    }
    async saveReportedContent(report) {
        await this.db
            .collection('video_reported_content')
            .doc(report.reportId)
            .set(report, { merge: true });
    }
    async getReportedContent(reportId) {
        const snap = await this.db.collection('video_reported_content').doc(reportId).get();
        return snap.exists ? snap.data() : null;
    }
    async listReportedContent(limit = 50) {
        const snap = await this.db
            .collection('video_reported_content')
            .orderBy('createdAtMs', 'desc')
            .limit(limit)
            .get();
        return snap.docs.map((d) => d.data());
    }
}
exports.FirestoreVideoStudioStore = FirestoreVideoStudioStore;
class InMemoryVideoStudioStore {
    constructor() {
        this.providerConfigs = new Map();
        this.providerSecrets = new Map();
        this.providerUsage = new Map();
        this.storyboards = new Map();
        this.jobs = new Map();
        this.projects = new Map();
        this.folders = new Map();
        this.reports = new Map();
    }
    async getProviderConfig(providerId) {
        const r = this.providerConfigs.get(providerId);
        return r ? { ...r } : null;
    }
    async listProviderConfigs() {
        return Array.from(this.providerConfigs.values()).map((v) => ({ ...v }));
    }
    async saveProviderConfig(record) {
        this.providerConfigs.set(record.providerId, { ...record });
    }
    async getProviderSecret(providerId) {
        const r = this.providerSecrets.get(providerId);
        return r ? { ...r } : null;
    }
    async saveProviderSecret(record) {
        this.providerSecrets.set(record.providerId, { ...record });
    }
    async incrementProviderUsage(params) {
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
    async listProviderUsage(limit = 30) {
        return Array.from(this.providerUsage.values())
            .sort((a, b) => b.updatedAtMs - a.updatedAtMs)
            .slice(0, limit)
            .map((s) => ({ ...s }));
    }
    async saveStoryboard(storyboard) {
        this.storyboards.set(storyboard.storyboardId, structuredClone(storyboard));
    }
    async getStoryboard(storyboardId) {
        const s = this.storyboards.get(storyboardId);
        return s ? structuredClone(s) : null;
    }
    async listStoryboards(userId, limit = 30) {
        return Array.from(this.storyboards.values())
            .filter((s) => s.userId === userId)
            .sort((a, b) => b.updatedAtMs - a.updatedAtMs)
            .slice(0, limit)
            .map((s) => structuredClone(s));
    }
    async saveVideoJob(job) {
        this.jobs.set(job.jobId, { ...job });
    }
    async getVideoJob(jobId) {
        const j = this.jobs.get(jobId);
        return j ? { ...j } : null;
    }
    async getVideoJobByIdempotencyKey(userId, idempotencyKey) {
        for (const j of this.jobs.values()) {
            if (j.userId === userId && j.idempotencyKey === idempotencyKey) {
                return { ...j };
            }
        }
        return null;
    }
    async listVideoJobs(userId, limit = 50) {
        return Array.from(this.jobs.values())
            .filter((j) => !userId || j.userId === userId)
            .sort((a, b) => b.createdAtMs - a.createdAtMs)
            .slice(0, limit)
            .map((j) => ({ ...j }));
    }
    async saveProject(project) {
        this.projects.set(project.projectId, { ...project, tags: [...project.tags] });
    }
    async getProject(projectId) {
        const p = this.projects.get(projectId);
        return p ? { ...p, tags: [...p.tags] } : null;
    }
    async listProjects(userId, limit = 50) {
        return Array.from(this.projects.values())
            .filter((p) => p.userId === userId)
            .sort((a, b) => b.updatedAtMs - a.updatedAtMs)
            .slice(0, limit)
            .map((p) => ({ ...p, tags: [...p.tags] }));
    }
    async deleteProject(projectId) {
        this.projects.delete(projectId);
    }
    async saveFolder(folder) {
        this.folders.set(folder.folderId, { ...folder });
    }
    async getFolder(folderId) {
        const f = this.folders.get(folderId);
        return f ? { ...f } : null;
    }
    async listFolders(userId, limit = 30) {
        return Array.from(this.folders.values())
            .filter((f) => f.userId === userId)
            .sort((a, b) => b.createdAtMs - a.createdAtMs)
            .slice(0, limit)
            .map((f) => ({ ...f }));
    }
    async deleteFolder(folderId) {
        this.folders.delete(folderId);
    }
    async saveReportedContent(report) {
        this.reports.set(report.reportId, { ...report });
    }
    async getReportedContent(reportId) {
        const r = this.reports.get(reportId);
        return r ? { ...r } : null;
    }
    async listReportedContent(limit = 50) {
        return Array.from(this.reports.values())
            .sort((a, b) => b.createdAtMs - a.createdAtMs)
            .slice(0, limit)
            .map((r) => ({ ...r }));
    }
}
exports.InMemoryVideoStudioStore = InMemoryVideoStudioStore;
//# sourceMappingURL=store.js.map