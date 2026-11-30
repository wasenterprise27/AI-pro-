import * as admin from 'firebase-admin';
import {
  AdminUserRecord,
  AdvertisingEvent,
  AffiliateCampaign,
  AffiliateEvent,
  DailyUsageRecord,
  DefaultMonetizationConfig,
  MonetizationConfig,
  PurchaseTransaction,
  ReportPeriodType,
  RevenueReport,
  RewardTransaction,
  UserSubscription,
  UserWallet,
  WalletTransaction,
} from './types';

export interface UmeStore {
  getConfig(): Promise<MonetizationConfig>;
  saveConfig(config: MonetizationConfig): Promise<void>;
  isAdminUser(uid: string): Promise<boolean>;
  upsertAdminUser(record: AdminUserRecord): Promise<void>;

  getOrCreateWallet(userId: string): Promise<UserWallet>;
  saveWallet(wallet: UserWallet): Promise<void>;
  recordWalletTransaction(tx: WalletTransaction): Promise<void>;
  listWalletTransactions(userId: string, limit?: number): Promise<WalletTransaction[]>;
  listAllWalletTransactions(limit?: number): Promise<WalletTransaction[]>;

  getOrCreateSubscription(userId: string): Promise<UserSubscription>;
  saveSubscription(sub: UserSubscription): Promise<void>;
  listSubscriptions(limit?: number): Promise<UserSubscription[]>;

  createRewardNonce(reward: RewardTransaction): Promise<void>;
  getRewardByNonce(nonce: string): Promise<RewardTransaction | null>;
  getRewardBySsvTransactionId(ssvTxId: string): Promise<RewardTransaction | null>;
  countVerifiedRewardsForDay(userId: string, startOfDayMs: number): Promise<number>;
  saveRewardTransaction(reward: RewardTransaction): Promise<void>;
  listRewards(userId?: string, limit?: number): Promise<RewardTransaction[]>;

  getPurchaseByTokenHash(tokenHash: string): Promise<PurchaseTransaction | null>;
  savePurchaseTransaction(tx: PurchaseTransaction): Promise<void>;
  listPurchases(userId?: string, limit?: number): Promise<PurchaseTransaction[]>;

  saveAdvertisingEvent(event: AdvertisingEvent): Promise<void>;
  listAdvertisingEvents(userId?: string, limit?: number): Promise<AdvertisingEvent[]>;

  saveAffiliateCampaign(campaign: AffiliateCampaign): Promise<void>;
  getAffiliateCampaign(campaignId: string): Promise<AffiliateCampaign | null>;
  listAffiliateCampaigns(userId?: string, limit?: number): Promise<AffiliateCampaign[]>;
  saveAffiliateEvent(event: AffiliateEvent): Promise<void>;

  getDailyUsage(userId: string, dateKey: string): Promise<DailyUsageRecord | null>;
  saveDailyUsage(record: DailyUsageRecord): Promise<void>;

  incrementRevenueReport(
    periodType: ReportPeriodType,
    periodKey: string,
    deltas: Partial<
      Pick<
        RevenueReport,
        | 'estimatedAdMobRevenueUsd'
        | 'verifiedSubscriptionRevenueUsd'
        | 'verifiedIapRevenueUsd'
        | 'verifiedAffiliateCommissionUsd'
        | 'adImpressions'
        | 'rewardedCompletions'
        | 'subscriptionPurchases'
        | 'inAppPurchases'
        | 'aiCreditsConsumed'
      >
    >
  ): Promise<void>;
  getRevenueReport(periodType: ReportPeriodType, periodKey: string): Promise<RevenueReport>;
  listRevenueReports(periodType?: ReportPeriodType, limit?: number): Promise<RevenueReport[]>;
  countWallets(): Promise<number>;
  listWallets(limit?: number): Promise<UserWallet[]>;
}

function makeDefaultWallet(userId: string, nowMs = Date.now()): UserWallet {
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

function makeDefaultSubscription(userId: string, nowMs = Date.now()): UserSubscription {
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

function makeEmptyReport(
  periodType: ReportPeriodType,
  periodKey: string,
  nowMs = Date.now()
): RevenueReport {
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

export class FirestoreUmeStore implements UmeStore {
  constructor(private readonly db: admin.firestore.Firestore) {}

  async getConfig(): Promise<MonetizationConfig> {
    const snap = await this.db.collection('monetization_config').doc('global').get();
    if (!snap.exists) {
      return { ...DefaultMonetizationConfig };
    }
    const data = snap.data() as Partial<MonetizationConfig>;
    return {
      ...DefaultMonetizationConfig,
      ...data,
      subscriptionProducts: {
        ...DefaultMonetizationConfig.subscriptionProducts,
        ...(data.subscriptionProducts ?? {}),
      },
      iapProducts: {
        ...DefaultMonetizationConfig.iapProducts,
        ...(data.iapProducts ?? {}),
      },
    };
  }

  async saveConfig(config: MonetizationConfig): Promise<void> {
    await this.db.collection('monetization_config').doc('global').set(config, { merge: true });
  }

  async isAdminUser(uid: string): Promise<boolean> {
    const doc = await this.db.collection('admin_users').doc(uid).get();
    return doc.exists;
  }

  async upsertAdminUser(record: AdminUserRecord): Promise<void> {
    await this.db.collection('admin_users').doc(record.userId).set(record, { merge: true });
  }

  async getOrCreateWallet(userId: string): Promise<UserWallet> {
    const ref = this.db.collection('user_wallets').doc(userId);
    const snap = await ref.get();
    if (snap.exists) {
      return snap.data() as UserWallet;
    }
    const wallet = makeDefaultWallet(userId);
    await ref.set(wallet);
    return wallet;
  }

  async saveWallet(wallet: UserWallet): Promise<void> {
    await this.db.collection('user_wallets').doc(wallet.userId).set(wallet, { merge: true });
  }

  async recordWalletTransaction(tx: WalletTransaction): Promise<void> {
    await this.db.collection('wallet_transactions').doc(tx.txId).set(tx);
  }

  async listWalletTransactions(userId: string, limit = 50): Promise<WalletTransaction[]> {
    const snap = await this.db
      .collection('wallet_transactions')
      .where('userId', '==', userId)
      .orderBy('createdAtMs', 'desc')
      .limit(limit)
      .get();
    return snap.docs.map((d) => d.data() as WalletTransaction);
  }

  async listAllWalletTransactions(limit = 100): Promise<WalletTransaction[]> {
    const snap = await this.db
      .collection('wallet_transactions')
      .orderBy('createdAtMs', 'desc')
      .limit(limit)
      .get();
    return snap.docs.map((d) => d.data() as WalletTransaction);
  }

  async getOrCreateSubscription(userId: string): Promise<UserSubscription> {
    const ref = this.db.collection('user_subscriptions').doc(userId);
    const snap = await ref.get();
    if (snap.exists) {
      return snap.data() as UserSubscription;
    }
    const sub = makeDefaultSubscription(userId);
    await ref.set(sub);
    return sub;
  }

  async saveSubscription(sub: UserSubscription): Promise<void> {
    await this.db.collection('user_subscriptions').doc(sub.userId).set(sub, { merge: true });
  }

  async listSubscriptions(limit = 100): Promise<UserSubscription[]> {
    const snap = await this.db.collection('user_subscriptions').limit(limit).get();
    return snap.docs.map((d) => d.data() as UserSubscription);
  }

  async createRewardNonce(reward: RewardTransaction): Promise<void> {
    await this.db.collection('reward_transactions').doc(reward.rewardId).set(reward);
  }

  async getRewardByNonce(nonce: string): Promise<RewardTransaction | null> {
    const snap = await this.db
      .collection('reward_transactions')
      .where('nonce', '==', nonce)
      .limit(1)
      .get();
    return snap.empty ? null : (snap.docs[0].data() as RewardTransaction);
  }

  async getRewardBySsvTransactionId(ssvTxId: string): Promise<RewardTransaction | null> {
    if (!ssvTxId) return null;
    const snap = await this.db
      .collection('reward_transactions')
      .where('ssvTransactionId', '==', ssvTxId)
      .limit(1)
      .get();
    return snap.empty ? null : (snap.docs[0].data() as RewardTransaction);
  }

  async countVerifiedRewardsForDay(userId: string, startOfDayMs: number): Promise<number> {
    const snap = await this.db
      .collection('reward_transactions')
      .where('userId', '==', userId)
      .where('status', '==', 'VERIFIED')
      .where('verifiedAtMs', '>=', startOfDayMs)
      .get();
    return snap.size;
  }

  async saveRewardTransaction(reward: RewardTransaction): Promise<void> {
    await this.db.collection('reward_transactions').doc(reward.rewardId).set(reward, { merge: true });
  }

  async listRewards(userId?: string, limit = 50): Promise<RewardTransaction[]> {
    const base = userId
      ? this.db.collection('reward_transactions').where('userId', '==', userId)
      : this.db.collection('reward_transactions');
    const snap = await base.orderBy('createdAtMs', 'desc').limit(limit).get();
    return snap.docs.map((d) => d.data() as RewardTransaction);
  }

  async getPurchaseByTokenHash(tokenHash: string): Promise<PurchaseTransaction | null> {
    const snap = await this.db
      .collection('purchase_transactions')
      .where('purchaseTokenHash', '==', tokenHash)
      .limit(1)
      .get();
    return snap.empty ? null : (snap.docs[0].data() as PurchaseTransaction);
  }

  async savePurchaseTransaction(tx: PurchaseTransaction): Promise<void> {
    await this.db.collection('purchase_transactions').doc(tx.txId).set(tx, { merge: true });
  }

  async listPurchases(userId?: string, limit = 100): Promise<PurchaseTransaction[]> {
    const base = userId
      ? this.db.collection('purchase_transactions').where('userId', '==', userId)
      : this.db.collection('purchase_transactions');
    const snap = await base.orderBy('createdAtMs', 'desc').limit(limit).get();
    return snap.docs.map((d) => d.data() as PurchaseTransaction);
  }

  async saveAdvertisingEvent(event: AdvertisingEvent): Promise<void> {
    await this.db.collection('advertising_events').doc(event.eventId).set(event);
  }

  async listAdvertisingEvents(userId?: string, limit = 100): Promise<AdvertisingEvent[]> {
    const base = userId
      ? this.db.collection('advertising_events').where('userId', '==', userId)
      : this.db.collection('advertising_events');
    const snap = await base.orderBy('createdAtMs', 'desc').limit(limit).get();
    return snap.docs.map((d) => d.data() as AdvertisingEvent);
  }

  async saveAffiliateCampaign(campaign: AffiliateCampaign): Promise<void> {
    await this.db.collection('affiliate_campaigns').doc(campaign.campaignId).set(campaign, { merge: true });
  }

  async getAffiliateCampaign(campaignId: string): Promise<AffiliateCampaign | null> {
    const snap = await this.db.collection('affiliate_campaigns').doc(campaignId).get();
    return snap.exists ? (snap.data() as AffiliateCampaign) : null;
  }

  async listAffiliateCampaigns(userId?: string, limit = 50): Promise<AffiliateCampaign[]> {
    const base = userId
      ? this.db.collection('affiliate_campaigns').where('userId', '==', userId)
      : this.db.collection('affiliate_campaigns');
    const snap = await base.orderBy('updatedAtMs', 'desc').limit(limit).get();
    return snap.docs.map((d) => d.data() as AffiliateCampaign);
  }

  async saveAffiliateEvent(event: AffiliateEvent): Promise<void> {
    await this.db.collection('affiliate_events').doc(event.eventId).set(event);
  }

  async getDailyUsage(userId: string, dateKey: string): Promise<DailyUsageRecord | null> {
    const snap = await this.db.collection('usage_daily').doc(`${userId}_${dateKey}`).get();
    return snap.exists ? (snap.data() as DailyUsageRecord) : null;
  }

  async saveDailyUsage(record: DailyUsageRecord): Promise<void> {
    await this.db
      .collection('usage_daily')
      .doc(`${record.userId}_${record.dateKey}`)
      .set(record, { merge: true });
  }

  async incrementRevenueReport(
    periodType: ReportPeriodType,
    periodKey: string,
    deltas: Partial<
      Pick<
        RevenueReport,
        | 'estimatedAdMobRevenueUsd'
        | 'verifiedSubscriptionRevenueUsd'
        | 'verifiedIapRevenueUsd'
        | 'verifiedAffiliateCommissionUsd'
        | 'adImpressions'
        | 'rewardedCompletions'
        | 'subscriptionPurchases'
        | 'inAppPurchases'
        | 'aiCreditsConsumed'
      >
    >
  ): Promise<void> {
    const reportId = `${periodType.toLowerCase()}_${periodKey}`;
    const ref = this.db.collection('revenue_reports').doc(reportId);
    await this.db.runTransaction(async (trx) => {
      const snap = await trx.get(ref);
      const current = snap.exists
        ? (snap.data() as RevenueReport)
        : makeEmptyReport(periodType, periodKey);
      const updated: RevenueReport = {
        ...current,
        estimatedAdMobRevenueUsd: roundCurrency(
          current.estimatedAdMobRevenueUsd + (deltas.estimatedAdMobRevenueUsd ?? 0)
        ),
        verifiedSubscriptionRevenueUsd: roundCurrency(
          current.verifiedSubscriptionRevenueUsd + (deltas.verifiedSubscriptionRevenueUsd ?? 0)
        ),
        verifiedIapRevenueUsd: roundCurrency(
          current.verifiedIapRevenueUsd + (deltas.verifiedIapRevenueUsd ?? 0)
        ),
        verifiedAffiliateCommissionUsd: roundCurrency(
          current.verifiedAffiliateCommissionUsd + (deltas.verifiedAffiliateCommissionUsd ?? 0)
        ),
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

  async getRevenueReport(periodType: ReportPeriodType, periodKey: string): Promise<RevenueReport> {
    const reportId = `${periodType.toLowerCase()}_${periodKey}`;
    const snap = await this.db.collection('revenue_reports').doc(reportId).get();
    return snap.exists ? (snap.data() as RevenueReport) : makeEmptyReport(periodType, periodKey);
  }

  async listRevenueReports(periodType?: ReportPeriodType, limit = 30): Promise<RevenueReport[]> {
    const base = periodType
      ? this.db.collection('revenue_reports').where('periodType', '==', periodType)
      : this.db.collection('revenue_reports');
    const snap = await base.orderBy('periodKey', 'desc').limit(limit).get();
    return snap.docs.map((d) => d.data() as RevenueReport);
  }

  async countWallets(): Promise<number> {
    const snap = await this.db.collection('user_wallets').count().get();
    return snap.data().count;
  }

  async listWallets(limit = 100): Promise<UserWallet[]> {
    const snap = await this.db
      .collection('user_wallets')
      .orderBy('updatedAtMs', 'desc')
      .limit(limit)
      .get();
    return snap.docs.map((d) => d.data() as UserWallet);
  }
}

export class InMemoryUmeStore implements UmeStore {
  private config: MonetizationConfig = {
    ...DefaultMonetizationConfig,
    subscriptionProducts: { ...DefaultMonetizationConfig.subscriptionProducts },
    iapProducts: { ...DefaultMonetizationConfig.iapProducts },
  };
  private admins = new Map<string, AdminUserRecord>();
  private wallets = new Map<string, UserWallet>();
  private walletTxs = new Map<string, WalletTransaction>();
  private subscriptions = new Map<string, UserSubscription>();
  private rewards = new Map<string, RewardTransaction>();
  private purchases = new Map<string, PurchaseTransaction>();
  private adEvents = new Map<string, AdvertisingEvent>();
  private affiliateCampaigns = new Map<string, AffiliateCampaign>();
  private affiliateEvents = new Map<string, AffiliateEvent>();
  private dailyUsage = new Map<string, DailyUsageRecord>();
  private reports = new Map<string, RevenueReport>();

  async getConfig(): Promise<MonetizationConfig> {
    return structuredClone(this.config);
  }

  async saveConfig(config: MonetizationConfig): Promise<void> {
    this.config = structuredClone(config);
  }

  async isAdminUser(uid: string): Promise<boolean> {
    return this.admins.has(uid);
  }

  async upsertAdminUser(record: AdminUserRecord): Promise<void> {
    this.admins.set(record.userId, { ...record });
  }

  async getOrCreateWallet(userId: string): Promise<UserWallet> {
    const existing = this.wallets.get(userId);
    if (existing) return { ...existing };
    const created = makeDefaultWallet(userId);
    this.wallets.set(userId, created);
    return { ...created };
  }

  async saveWallet(wallet: UserWallet): Promise<void> {
    this.wallets.set(wallet.userId, { ...wallet });
  }

  async recordWalletTransaction(tx: WalletTransaction): Promise<void> {
    this.walletTxs.set(tx.txId, { ...tx });
  }

  async listWalletTransactions(userId: string, limit = 50): Promise<WalletTransaction[]> {
    return Array.from(this.walletTxs.values())
      .filter((t) => t.userId === userId)
      .sort((a, b) => b.createdAtMs - a.createdAtMs)
      .slice(0, limit);
  }

  async listAllWalletTransactions(limit = 100): Promise<WalletTransaction[]> {
    return Array.from(this.walletTxs.values())
      .sort((a, b) => b.createdAtMs - a.createdAtMs)
      .slice(0, limit);
  }

  async getOrCreateSubscription(userId: string): Promise<UserSubscription> {
    const existing = this.subscriptions.get(userId);
    if (existing) return { ...existing };
    const created = makeDefaultSubscription(userId);
    this.subscriptions.set(userId, created);
    return { ...created };
  }

  async saveSubscription(sub: UserSubscription): Promise<void> {
    this.subscriptions.set(sub.userId, { ...sub });
  }

  async listSubscriptions(limit = 100): Promise<UserSubscription[]> {
    return Array.from(this.subscriptions.values()).slice(0, limit);
  }

  async createRewardNonce(reward: RewardTransaction): Promise<void> {
    this.rewards.set(reward.rewardId, { ...reward });
  }

  async getRewardByNonce(nonce: string): Promise<RewardTransaction | null> {
    for (const r of this.rewards.values()) {
      if (r.nonce === nonce) return { ...r };
    }
    return null;
  }

  async getRewardBySsvTransactionId(ssvTxId: string): Promise<RewardTransaction | null> {
    if (!ssvTxId) return null;
    for (const r of this.rewards.values()) {
      if (r.ssvTransactionId === ssvTxId) return { ...r };
    }
    return null;
  }

  async countVerifiedRewardsForDay(userId: string, startOfDayMs: number): Promise<number> {
    let count = 0;
    for (const r of this.rewards.values()) {
      if (r.userId === userId && r.status === 'VERIFIED' && r.verifiedAtMs >= startOfDayMs) {
        count++;
      }
    }
    return count;
  }

  async saveRewardTransaction(reward: RewardTransaction): Promise<void> {
    this.rewards.set(reward.rewardId, { ...reward });
  }

  async listRewards(userId?: string, limit = 50): Promise<RewardTransaction[]> {
    return Array.from(this.rewards.values())
      .filter((r) => !userId || r.userId === userId)
      .sort((a, b) => b.createdAtMs - a.createdAtMs)
      .slice(0, limit);
  }

  async getPurchaseByTokenHash(tokenHash: string): Promise<PurchaseTransaction | null> {
    for (const p of this.purchases.values()) {
      if (p.purchaseTokenHash === tokenHash) return { ...p };
    }
    return null;
  }

  async savePurchaseTransaction(tx: PurchaseTransaction): Promise<void> {
    this.purchases.set(tx.txId, { ...tx });
  }

  async listPurchases(userId?: string, limit = 100): Promise<PurchaseTransaction[]> {
    return Array.from(this.purchases.values())
      .filter((p) => !userId || p.userId === userId)
      .sort((a, b) => b.createdAtMs - a.createdAtMs)
      .slice(0, limit);
  }

  async saveAdvertisingEvent(event: AdvertisingEvent): Promise<void> {
    this.adEvents.set(event.eventId, { ...event });
  }

  async listAdvertisingEvents(userId?: string, limit = 100): Promise<AdvertisingEvent[]> {
    return Array.from(this.adEvents.values())
      .filter((e) => !userId || e.userId === userId)
      .sort((a, b) => b.createdAtMs - a.createdAtMs)
      .slice(0, limit);
  }

  async saveAffiliateCampaign(campaign: AffiliateCampaign): Promise<void> {
    this.affiliateCampaigns.set(campaign.campaignId, { ...campaign });
  }

  async getAffiliateCampaign(campaignId: string): Promise<AffiliateCampaign | null> {
    const c = this.affiliateCampaigns.get(campaignId);
    return c ? { ...c } : null;
  }

  async listAffiliateCampaigns(userId?: string, limit = 50): Promise<AffiliateCampaign[]> {
    return Array.from(this.affiliateCampaigns.values())
      .filter((c) => !userId || c.userId === userId)
      .sort((a, b) => b.updatedAtMs - a.updatedAtMs)
      .slice(0, limit);
  }

  async saveAffiliateEvent(event: AffiliateEvent): Promise<void> {
    this.affiliateEvents.set(event.eventId, { ...event });
  }

  async getDailyUsage(userId: string, dateKey: string): Promise<DailyUsageRecord | null> {
    return this.dailyUsage.get(`${userId}_${dateKey}`) ?? null;
  }

  async saveDailyUsage(record: DailyUsageRecord): Promise<void> {
    this.dailyUsage.set(`${record.userId}_${record.dateKey}`, { ...record });
  }

  async incrementRevenueReport(
    periodType: ReportPeriodType,
    periodKey: string,
    deltas: Partial<
      Pick<
        RevenueReport,
        | 'estimatedAdMobRevenueUsd'
        | 'verifiedSubscriptionRevenueUsd'
        | 'verifiedIapRevenueUsd'
        | 'verifiedAffiliateCommissionUsd'
        | 'adImpressions'
        | 'rewardedCompletions'
        | 'subscriptionPurchases'
        | 'inAppPurchases'
        | 'aiCreditsConsumed'
      >
    >
  ): Promise<void> {
    const reportId = `${periodType.toLowerCase()}_${periodKey}`;
    const current = this.reports.get(reportId) ?? makeEmptyReport(periodType, periodKey);
    this.reports.set(reportId, {
      ...current,
      estimatedAdMobRevenueUsd: roundCurrency(
        current.estimatedAdMobRevenueUsd + (deltas.estimatedAdMobRevenueUsd ?? 0)
      ),
      verifiedSubscriptionRevenueUsd: roundCurrency(
        current.verifiedSubscriptionRevenueUsd + (deltas.verifiedSubscriptionRevenueUsd ?? 0)
      ),
      verifiedIapRevenueUsd: roundCurrency(
        current.verifiedIapRevenueUsd + (deltas.verifiedIapRevenueUsd ?? 0)
      ),
      verifiedAffiliateCommissionUsd: roundCurrency(
        current.verifiedAffiliateCommissionUsd + (deltas.verifiedAffiliateCommissionUsd ?? 0)
      ),
      adImpressions: current.adImpressions + (deltas.adImpressions ?? 0),
      rewardedCompletions: current.rewardedCompletions + (deltas.rewardedCompletions ?? 0),
      subscriptionPurchases: current.subscriptionPurchases + (deltas.subscriptionPurchases ?? 0),
      inAppPurchases: current.inAppPurchases + (deltas.inAppPurchases ?? 0),
      aiCreditsConsumed: current.aiCreditsConsumed + (deltas.aiCreditsConsumed ?? 0),
      updatedAtMs: Date.now(),
    });
  }

  async getRevenueReport(periodType: ReportPeriodType, periodKey: string): Promise<RevenueReport> {
    const reportId = `${periodType.toLowerCase()}_${periodKey}`;
    return this.reports.get(reportId) ?? makeEmptyReport(periodType, periodKey);
  }

  async listRevenueReports(periodType?: ReportPeriodType, limit = 30): Promise<RevenueReport[]> {
    return Array.from(this.reports.values())
      .filter((r) => !periodType || r.periodType === periodType)
      .sort((a, b) => b.periodKey.localeCompare(a.periodKey))
      .slice(0, limit);
  }

  async countWallets(): Promise<number> {
    return this.wallets.size;
  }

  async listWallets(limit = 100): Promise<UserWallet[]> {
    return Array.from(this.wallets.values())
      .sort((a, b) => b.updatedAtMs - a.updatedAtMs)
      .slice(0, limit);
  }
}

export function roundCurrency(value: number): number {
  return Math.round(value * 10000) / 10000;
}
