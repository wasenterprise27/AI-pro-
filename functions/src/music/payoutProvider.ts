export interface PayoutProviderSpec {
  providerId: 'STRIPE_CONNECT' | 'PAYSTACK' | 'WISE' | 'BANK_MANUAL_REVIEW';
  displayName: string;
  supportedCountries: string[];
  supportedCurrencies: string[];
  configured: boolean;
  missingRequirements: string[];
}

export interface PayoutExecutionResult {
  executed: boolean;
  confirmed: boolean;
  providerRef: string;
  message: string;
}

const SUPPORTED_PAYOUT_PROVIDERS: Array<Omit<PayoutProviderSpec, 'configured' | 'missingRequirements'>> = [
  {
    providerId: 'STRIPE_CONNECT',
    displayName: 'Stripe Connect Express',
    supportedCountries: ['US', 'GB', 'CA', 'DE', 'FR', 'AU', 'SG'],
    supportedCurrencies: ['USD', 'GBP', 'CAD', 'EUR', 'AUD', 'SGD'],
  },
  {
    providerId: 'PAYSTACK',
    displayName: 'Paystack Transfers',
    supportedCountries: ['NG', 'GH', 'KE', 'ZA'],
    supportedCurrencies: ['NGN', 'GHS', 'KES', 'ZAR', 'USD'],
  },
  {
    providerId: 'WISE',
    displayName: 'Wise Borderless Payouts',
    supportedCountries: ['US', 'GB', 'EU', 'CA', 'NG', 'IN', 'BR', 'AU'],
    supportedCurrencies: ['USD', 'GBP', 'EUR', 'CAD', 'NGN', 'INR', 'BRL', 'AUD'],
  },
  {
    providerId: 'BANK_MANUAL_REVIEW',
    displayName: 'Verified Bank / Manual Treasury Transfer',
    supportedCountries: ['US', 'GB', 'NG', 'CA', 'GH', 'KE', 'ZA', 'DE', 'FR', 'AU'],
    supportedCurrencies: ['USD', 'GBP', 'NGN', 'CAD', 'EUR'],
  },
];

export function listPayoutProviderCapabilities(): PayoutProviderSpec[] {
  const stripeKey = process.env.STRIPE_SECRET_KEY?.trim() ?? '';
  const paystackKey = process.env.PAYSTACK_SECRET_KEY?.trim() ?? '';
  const wiseKey = process.env.WISE_API_TOKEN?.trim() ?? '';

  return SUPPORTED_PAYOUT_PROVIDERS.map((p) => {
    const missing: string[] = [];
    let configured = false;
    if (p.providerId === 'STRIPE_CONNECT') {
      configured = stripeKey.length > 0;
      if (!configured) missing.push('Set STRIPE_SECRET_KEY on Cloud Functions backend.');
    } else if (p.providerId === 'PAYSTACK') {
      configured = paystackKey.length > 0;
      if (!configured) missing.push('Set PAYSTACK_SECRET_KEY on Cloud Functions backend.');
    } else if (p.providerId === 'WISE') {
      configured = wiseKey.length > 0;
      if (!configured) missing.push('Set WISE_API_TOKEN on Cloud Functions backend.');
    } else {
      // Manual treasury confirmation requires admin to confirm external bank settlement reference
      configured = true;
    }
    return {
      ...p,
      configured,
      missingRequirements: missing,
    };
  });
}

export function validateCountryAndCurrencyForProvider(
  providerId: string,
  countryCode: string,
  currencyCode: string
): { valid: boolean; reason?: string } {
  const spec = SUPPORTED_PAYOUT_PROVIDERS.find((p) => p.providerId === providerId);
  if (!spec) {
    return { valid: false, reason: `Unknown payout provider: ${providerId}` };
  }
  const country = countryCode.toUpperCase();
  const currency = currencyCode.toUpperCase();
  if (!spec.supportedCountries.includes(country)) {
    return {
      valid: false,
      reason: `${spec.displayName} does not support country '${country}'. Supported: ${spec.supportedCountries.join(', ')}`,
    };
  }
  if (!spec.supportedCurrencies.includes(currency)) {
    return {
      valid: false,
      reason: `${spec.displayName} does not support currency '${currency}'. Supported: ${spec.supportedCurrencies.join(', ')}`,
    };
  }
  return { valid: true };
}
