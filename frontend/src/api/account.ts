import type { Me, OnboardingDetails } from "../types/Account";
import { apiRequest } from "./client";

export function getMe(): Promise<Me> {
  return apiRequest("/api/me");
}

/**
 * Tells Clerova a new account exists, with the link it came from, before
 * workspace setup, so the source isn't lost if they stop here. Safe to repeat.
 */
export function recordSignup(details: {
  source: string | null;
  industry: string | null;
  country: string | null;
  fullName: string | null;
}): Promise<void> {
  return apiRequest("/api/signups", { method: "POST", body: details });
}

export function completeOnboarding(
  details: OnboardingDetails
): Promise<Me> {
  return apiRequest("/api/onboarding", {
    method: "POST",
    body: details,
  });
}

export function updateAccount(details: {
  fullName: string;
  organizationName: string;
}): Promise<Me> {
  return apiRequest("/api/me", {
    method: "PATCH",
    body: details,
  });
}

/** The workspace's time zone, used for invoice dates and the monthly export. */
export function setTimeZone(timeZone: string): Promise<Me> {
  return apiRequest("/api/me/time-zone", { method: "PUT", body: { timeZone } });
}

/** This device's time zone, like America/Chicago, or null if the browser can't tell. */
export function deviceTimeZone(): string | null {
  try {
    return Intl.DateTimeFormat().resolvedOptions().timeZone || null;
  } catch {
    return null;
  }
}
