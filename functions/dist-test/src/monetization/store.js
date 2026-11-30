"use strict";
Object.defineProperty(exports, "__esModule", { value: true });
exports.InMemoryUmeStore = exports.FirestoreUmeStore = void 0;
exports.roundCurrency = roundCurrency;
const types_1 = require("./types");
function makeDefaultWallet(userId, nowMs = Date.now()) {
    return {
        userId,
        availableCredits: 10,
        rewardCredits: 10,
        purchasedCredits: 0,
        lifetimeEarnedCredits: 10,
        lifetimeSpentCredits: 0,
        updatedAtMs: nowMs,
    };
}
function makeDefaultSubscription(userId, nowMs = Date.now()) {
    return {
        userId,
        planTier: 'FREE',
        billingCycle: 'NONE',
        status: 'ACTIVE',
        productId: '',
        autoRenewing: false,
        currentPeriodEndMs: 0,
        lastVerifiedAtMs: nowMs,
        purchaseTokenHash: '',
    };
}
function makeEmptyReport(periodType, periodKey, nowMs = Date.now()) {
    return {
        reportId: `${periodType.toLowerCase()}_${periodKey}`,
        periodType,
        periodKey,
        estimatedAdMobRevenueUsd: 0,
        verifiedSubscriptionRevenueUsd: 0,
        verifiedIapRevenueUsd: 0,
        verifiedAffiliateCommissionUsd: 0,
        adImpressions: 0,
        rewardedCompletions: 0,
        subscriptionPurchases: 0,
        inAppPurchases: 0,
        aiCreditsConsumed: 0,
        updatedAtMs: nowMs,
    };
}
class FirestoreUmeStore {
    constructor(db) {
        this.db = db;
    }
    async getConfig() {
        const snap = await this.db.collection('monetization_config').doc('global').get();
        if (!snap.exists) {
            return { ...types_1.DefaultMonetizationConfig };
        }
        const data = snap.data();
        return {
            ...types_1.DefaultMonetizationConfig,
            ...data,
            subscriptionProducts: {
                ...types_1.DefaultMonetizationConfig.subscriptionProducts,
                ...(data.subscriptionProducts ?? {}),
            },
            iapProducts: {
                ...types_1.DefaultMonetizationConfig.iapProducts,
                ...(data.iapProducts ?? {}),
            },
        };
    }
    async saveConfig(config) {
        await this.db.collection('monetization_config').doc('global').set(config, { merge: true });
    }
    async isAdminUser(uid) {
        const doc = await this.db.collection('admin_users').doc(uid).get();
        return doc.exists;
    }
    async upsertAdminUser(record) {
        await this.db.collection('admin_users').doc(record.userId).set(record, { merge: true });
    }
    async getOrCreateWallet(userId) {
        const ref = this.db.collection('user_wallets').doc(userId);
        const snap = await ref.get();
        if (snap.exists) {
            return snap.data();
        }
        const wallet = makeDefaultWallet(userId);
        await ref.set(wallet);
        return wallet;
    }
    async saveWallet(wallet) {
        await this.db.collection('user_wallets').doc(wallet.userId).set(wallet, { merge: true });
    }
    async recordWalletTransaction(tx) {
        await this.db.collection('wallet_transactions').doc(tx.txId).set(tx);
    }
    async listWalletTransactions(userId, limit = 50) {
        const snap = await this.db
            .collection('wallet_transactions')
            .where('userId', '==', userId)
            .orderBy('createdAtMs', 'desc')
            .limit(limit)
            .get();
        return snap.docs.map((d) => d.data());
    }
    async listAllWalletTransactions(limit = 100) {
        const snap = await this.db
            .collection('wallet_transactions')
            .orderBy('createdAtMs', 'desc')
            .limit(limit)
            .get();
        return snap.docs.map((d) => d.data());
    }
    async getOrCreateSubscription(userId) {
        const ref = this.db.collection('user_subscriptions').doc(userId);
        const snap = await ref.get();
        if (snap.exists) {
            return snap.data();
        }
        const sub = makeDefaultSubscription(userId);
        await ref.set(sub);
        return sub;
    }
    async saveSubscription(sub) {
        await this.db.collection('user_subscriptions').doc(sub.userId).set(sub, { merge: true });
    }
    async listSubscriptions(limit = 100) {
        const snap = await this.db.collection('user_subscriptions').limit(limit).get();
        return snap.docs.map((d) => d.data());
    }
    async createRewardNonce(reward) {
        await this.db.collection('reward_transactions').doc(reward.rewardId).set(reward);
    }
    async getRewardByNonce(nonce) {
        const snap = await this.db
            .collection('reward_transactions')
            .where('nonce', '==', nonce)
            .limit(1)
            .get();
        return snap.empty ? null : snap.docs[0].data();
    }
    async getRewardBySsvTransactionId(ssvTxId) {
        if (!ssvTxId)
            return null;
        const snap = await this.db
            .collection('reward_transactions')
            .where('ssvTransactionId', '==', ssvTxId)
            .limit(1)
            .get();
        return snap.empty ? null : snap.docs[0].data();
    }
    async countVerifiedRewardsForDay(userId, startOfDayMs) {
        const snap = await this.db
            .collection('reward_transactions')
            .where('userId', '==', userId)
            .where('status', '==', 'VERIFIED')
            .where('verifiedAtMs', '>=', startOfDayMs)
            .get();
        return snap.size;
    }
    async saveRewardTransaction(reward) {
        await this.db.collection('reward_transactions').doc(reward.rewardId).set(reward, { merge: true });
    }
    async listRewards(userId, limit = 50) {
        const base = userId
            ? this.db.collection('reward_transactions').where('userId', '==', userId)
            : this.db.collection('reward_transactions');
        const snap = await base.orderBy('createdAtMs', 'desc').limit(limit).get();
        return snap.docs.map((d) => d.data());
    }
    async getPurchaseByTokenHash(tokenHash) {
        const snap = await this.db
            .collection('purchase_transactions')
            .where('purchaseTokenHash', '==', tokenHash)
            .limit(1)
            .get();
        return snap.empty ? null : snap.docs[0].data();
    }
    async savePurchaseTransaction(tx) {
        await this.db.collection('purchase_transactions').doc(tx.txId).set(tx, { merge: true });
    }
    async listPurchases(userId, limit = 100) {
        const base = userId
            ? this.db.collection('purchase_transactions').where('userId', '==', userId)
            : this.db.collection('purchase_transactions');
        const snap = await base.orderBy('createdAtMs', 'desc').limit(limit).get();
        return snap.docs.map((d) => d.data());
    }
    async saveAdvertisingEvent(event) {
        await this.db.collection('advertising_events').doc(event.eventId).set(event);
    }
    async listAdvertisingEvents(userId, limit = 100) {
        const base = userId
            ? this.db.collection('advertising_events').where('userId', '==', userId)
            : this.db.collection('advertising_events');
        const snap = await base.orderBy('createdAtMs', 'desc').limit(limit).get();
        return snap.docs.map((d) => d.data());
    }
    async saveAffiliateCampaign(campaign) {
        await this.db.collection('affiliate_campaigns').doc(campaign.campaignId).set(campaign, { merge: true });
    }
    async getAffiliateCampaign(campaignId) {
        const snap = await this.db.collection('affiliate_campaigns').doc(campaignId).get();
        return snap.exists ? snap.data() : null;
    }
    async listAffiliateCampaigns(userId, limit = 50) {
        const base = userId
            ? this.db.collection('affiliate_campaigns').where('userId', '==', userId)
            : this.db.collection('affiliate_campaigns');
        const snap = await base.orderBy('updatedAtMs', 'desc').limit(limit).get();
        return snap.docs.map((d) => d.data());
    }
    async saveAffiliateEvent(event) {
        await this.db.collection('affiliate_events').doc(event.eventId).set(event);
    }
    async getDailyUsage(userId, dateKey) {
        const snap = await this.db.collection('usage_daily').doc(`${userId}_${dateKey}`).get();
        return snap.exists ? snap.data() : null;
    }
    async saveDailyUsage(record) {
        await this.db
            .collection('usage_daily')
            .doc(`${record.userId}_${record.dateKey}`)
            .set(record, { merge: true });
    }
    async incrementRevenueReport(periodType, periodKey, deltas) {
        const reportId = `${periodType.toLowerCase()}_${periodKey}`;
        const ref = this.db.collection('revenue_reports').doc(reportId);
        await this.db.runTransaction(async (trx) => {
            const snap = await trx.get(ref);
            const current = snap.exists
                ? snap.data()
                : makeEmptyReport(periodType, periodKey);
            const updated = {
                ...current,
                estimatedAdMobRevenueUsd: roundCurrency(current.estimatedAdMobRevenueUsd + (deltas.estimatedAdMobRevenueUsd ?? 0)),
                verifiedSubscriptionRevenueUsd: roundCurrency(current.verifiedSubscriptionRevenueUsd + (deltas.verifiedSubscriptionRevenueUsd ?? 0)),
                verifiedIapRevenueUsd: roundCurrency(current.verifiedIapRevenueUsd + (deltas.verifiedIapRevenueUsd ?? 0)),
                verifiedAffiliateCommissionUsd: roundCurrency(current.verifiedAffiliateCommissionUsd + (deltas.verifiedAffiliateCommissionUsd ?? 0)),
                adImpressions: current.adImpressions + (deltas.adImpressions ?? 0),
                rewardedCompletions: current.rewardedCompletions + (deltas.rewardedCompletions ?? 0),
                subscriptionPurchases: current.subscriptionPurchases + (deltas.subscriptionPurchases ?? 0),
                inAppPurchases: current.inAppPurchases + (deltas.inAppPurchases ?? 0),
                aiCreditsConsumed: current.aiCreditsConsumed + (deltas.aiCreditsConsumed ?? 0),
                updatedAtMs: Date.now(),
            };
            trx.set(ref, updated);
        });
    }
    async getRevenueReport(periodType, periodKey) {
        const reportId = `${periodType.toLowerCase()}_${periodKey}`;
        const snap = await this.db.collection('revenue_reports').doc(reportId).get();
        return snap.exists ? snap.data() : makeEmptyReport(periodType, periodKey);
    }
    async listRevenueReports(periodType, limit = 30) {
        const base = periodType
            ? this.db.collection('revenue_reports').where('periodType', '==', periodType)
            : this.db.collection('revenue_reports');
        const snap = await base.orderBy('periodKey', 'desc').limit(limit).get();
        return snap.docs.map((d) => d.data());
    }
    async countWallets() {
        const snap = await this.db.collection('user_wallets').count().get();
        return snap.data().count;
    }
    async listWallets(limit = 100) {
        const snap = await this.db
            .collection('user_wallets')
            .orderBy('updatedAtMs', 'desc')
            .limit(limit)
            .get();
        return snap.docs.map((d) => d.data());
    }
}
exports.FirestoreUmeStore = FirestoreUmeStore;
class InMemoryUmeStore {
    constructor() {
        this.config = {
            ...types_1.DefaultMonetizationConfig,
            subscriptionProducts: { ...types_1.DefaultMonetizationConfig.subscriptionProducts },
            iapProducts: { ...types_1.DefaultMonetizationConfig.iapProducts },
        };
        this.admins = new Map();
        this.wallets = new Map();
        this.walletTxs = new Map();
        this.subscriptions = new Map();
        this.rewards = new Map();
        this.purchases = new Map();
        this.adEvents = new Map();
        this.affiliateCampaigns = new Map();
        this.affiliateEvents = new Map();
        this.dailyUsage = new Map();
        this.reports = new Map();
    }
    async getConfig() {
        return structuredClone(this.config);
    }
    async saveConfig(config) {
        this.config = structuredClone(config);
    }
    async isAdminUser(uid) {
        return this.admins.has(uid);
    }
    async upsertAdminUser(record) {
        this.admins.set(record.userId, { ...record });
    }
    async getOrCreateWallet(userId) {
        const existing = this.wallets.get(userId);
        if (existing)
            return { ...existing };
        const created = makeDefaultWallet(userId);
        this.wallets.set(userId, created);
        return { ...created };
    }
    async saveWallet(wallet) {
        this.wallets.set(wallet.userId, { ...wallet });
    }
    async recordWalletTransaction(tx) {
        this.walletTxs.set(tx.txId, { ...tx });
    }
    async listWalletTransactions(userId, limit = 50) {
        return Array.from(this.walletTxs.values())
            .filter((t) => t.userId === userId)
            .sort((a, b) => b.createdAtMs - a.createdAtMs)
            .slice(0, limit);
    }
    async listAllWalletTransactions(limit = 100) {
        return Array.from(this.walletTxs.values())
            .sort((a, b) => b.createdAtMs - a.createdAtMs)
            .slice(0, limit);
    }
    async getOrCreateSubscription(userId) {
        const existing = this.subscriptions.get(userId);
        if (existing)
            return { ...existing };
        const created = makeDefaultSubscription(userId);
        this.subscriptions.set(userId, created);
        return { ...created };
    }
    async saveSubscription(sub) {
        this.subscriptions.set(sub.userId, { ...sub });
    }
    async listSubscriptions(limit = 100) {
        return Array.from(this.subscriptions.values()).slice(0, limit);
    }
    async createRewardNonce(reward) {
        this.rewards.set(reward.rewardId, { ...reward });
    }
    async getRewardByNonce(nonce) {
        for (const r of this.rewards.values()) {
            if (r.nonce === nonce)
                return { ...r };
        }
        return null;
    }
    async getRewardBySsvTransactionId(ssvTxId) {
        if (!ssvTxId)
            return null;
        for (const r of this.rewards.values()) {
            if (r.ssvTransactionId === ssvTxId)
                return { ...r };
        }
        return null;
    }
    async countVerifiedRewardsForDay(userId, startOfDayMs) {
        let count = 0;
        for (const r of this.rewards.values()) {
            if (r.userId === userId && r.status === 'VERIFIED' && r.verifiedAtMs >= startOfDayMs) {
                count++;
            }
        }
        return count;
    }
    async saveRewardTransaction(reward) {
        this.rewards.set(reward.rewardId, { ...reward });
    }
    async listRewards(userId, limit = 50) {
        return Array.from(this.rewards.values())
            .filter((r) => !userId || r.userId === userId)
            .sort((a, b) => b.createdAtMs - a.createdAtMs)
            .slice(0, limit);
    }
    async getPurchaseByTokenHash(tokenHash) {
        for (const p of this.purchases.values()) {
            if (p.purchaseTokenHash === tokenHash)
                return { ...p };
        }
        return null;
    }
    async savePurchaseTransaction(tx) {
        this.purchases.set(tx.txId, { ...tx });
    }
    async listPurchases(userId, limit = 100) {
        return Array.from(this.purchases.values())
            .filter((p) => !userId || p.userId === userId)
            .sort((a, b) => b.createdAtMs - a.createdAtMs)
            .slice(0, limit);
    }
    async saveAdvertisingEvent(event) {
        this.adEvents.set(event.eventId, { ...event });
    }
    async listAdvertisingEvents(userId, limit = 100) {
        return Array.from(this.adEvents.values())
            .filter((e) => !userId || e.userId === userId)
            .sort((a, b) => b.createdAtMs - a.createdAtMs)
            .slice(0, limit);
    }
    async saveAffiliateCampaign(campaign) {
        this.affiliateCampaigns.set(campaign.campaignId, { ...campaign });
    }
    async getAffiliateCampaign(campaignId) {
        const c = this.affiliateCampaigns.get(campaignId);
        return c ? { ...c } : null;
    }
    async listAffiliateCampaigns(userId, limit = 50) {
        return Array.from(this.affiliateCampaigns.values())
            .filter((c) => !userId || c.userId === userId)
            .sort((a, b) => b.updatedAtMs - a.updatedAtMs)
            .slice(0, limit);
    }
    async saveAffiliateEvent(event) {
        this.affiliateEvents.set(event.eventId, { ...event });
    }
    async getDailyUsage(userId, dateKey) {
        return this.dailyUsage.get(`${userId}_${dateKey}`) ?? null;
    }
    async saveDailyUsage(record) {
        this.dailyUsage.set(`${record.userId}_${record.dateKey}`, { ...record });
    }
    async incrementRevenueReport(periodType, periodKey, deltas) {
        const reportId = `${periodType.toLowerCase()}_${periodKey}`;
        const current = this.reports.get(reportId) ?? makeEmptyReport(periodType, periodKey);
        this.reports.set(reportId, {
            ...current,
            estimatedAdMobRevenueUsd: roundCurrency(current.estimatedAdMobRevenueUsd + (deltas.estimatedAdMobRevenueUsd ?? 0)),
            verifiedSubscriptionRevenueUsd: roundCurrency(current.verifiedSubscriptionRevenueUsd + (deltas.verifiedSubscriptionRevenueUsd ?? 0)),
            verifiedIapRevenueUsd: roundCurrency(current.verifiedIapRevenueUsd + (deltas.verifiedIapRevenueUsd ?? 0)),
            verifiedAffiliateCommissionUsd: roundCurrency(current.verifiedAffiliateCommissionUsd + (deltas.verifiedAffiliateCommissionUsd ?? 0)),
            adImpressions: current.adImpressions + (deltas.adImpressions ?? 0),
            rewardedCompletions: current.rewardedCompletions + (deltas.rewardedCompletions ?? 0),
            subscriptionPurchases: current.subscriptionPurchases + (deltas.subscriptionPurchases ?? 0),
            inAppPurchases: current.inAppPurchases + (deltas.inAppPurchases ?? 0),
            aiCreditsConsumed: current.aiCreditsConsumed + (deltas.aiCreditsConsumed ?? 0),
            updatedAtMs: Date.now(),
        });
    }
    async getRevenueReport(periodType, periodKey) {
        const reportId = `${periodType.toLowerCase()}_${periodKey}`;
        return this.reports.get(reportId) ?? makeEmptyReport(periodType, periodKey);
    }
    async listRevenueReports(periodType, limit = 30) {
        return Array.from(this.reports.values())
            .filter((r) => !periodType || r.periodType === periodType)
            .sort((a, b) => b.periodKey.localeCompare(a.periodKey))
            .slice(0, limit);
    }
    async countWallets() {
        return this.wallets.size;
    }
    async listWallets(limit = 100) {
        return Array.from(this.wallets.values())
            .sort((a, b) => b.updatedAtMs - a.updatedAtMs)
            .slice(0, limit);
    }
}
exports.InMemoryUmeStore = InMemoryUmeStore;
function roundCurrency(value) {
    return Math.round(value * 10000) / 10000;
}
//# sourceMappingURL=store.js.map