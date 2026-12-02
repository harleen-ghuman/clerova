import { useEffect, useState, type FormEvent } from "react";

import { getChosenIndustry, prefilledEmail, takeSessionEndedMessage, wantsSignIn } from "../auth/referral";
import { friendlyError } from "../auth/friendlyError";
import { MIN_PASSWORD_LENGTH, PASSWORD_HINT, passwordProblem } from "../auth/passwordRules";
import { fetchGoogleSignInEnabled, supabase } from "../auth/supabase";
import { GoogleSignInButton } from "../components/GoogleSignInButton";
import { TRUCKING_ENABLED } from "../config";

type AuthMode =
  | "sign-in"
  | "sign-up"
  | "check-email"
  | "forgot-password"
  | "reset-password";

interface AuthPageProps {
  /** Set when the user arrived from a password reset email. */
  recoveringPassword: boolean;
  onPasswordReset: () => void;
}


const GOOGLE_KEY = "clerova.googleSignIn";

/** Last known answer, so the button doesn't jump in on every visit. */
function cachedGoogleSignIn(): boolean {
  try {
    return window.localStorage.getItem(GOOGLE_KEY) !== "off";
  } catch {
    return true;
  }
}

function returnParams(): URLSearchParams {
  return new URLSearchParams(
    window.location.search + "&" + window.location.hash.replace(/^#/, "")
  );
}

/** An email link (confirm, reset or change email) that expired or was used. */
function isExpiredEmailLink(): boolean {
  const params = returnParams();
  return (
    params.get("error_code") === "otp_expired" ||
    (params.get("error_description") ?? "").toLowerCase().includes("link")
  );
}

/** Set when Google or an email link sends the user back without signing them in. */
function oauthError(): string | null {
  const params = returnParams();

  if (!params.get("error")) {
    return null;
  }

  if (isExpiredEmailLink()) {
    return "This email link has expired or was already used. If you already confirmed your email, just sign in. To reset your password, use Forgot password? for a new link.";
  }

  return params.get("error") === "access_denied"
    ? "Google sign-in was cancelled. Try again, or use your email."
    : "Google sign-in didn't work. Try again, or use your email.";
}

export function AuthPage({
  recoveringPassword,
  onPasswordReset,
}: AuthPageProps) {
  const [mode, setMode] = useState<AuthMode>(() =>
    recoveringPassword
      ? "reset-password"
      : wantsSignIn() || isExpiredEmailLink()
        ? "sign-in"
        : "sign-up"
  );
  const [email, setEmail] = useState(prefilledEmail);
  // Set by the website's trucking or property management page, else unknown
  const [industry] = useState(getChosenIndustry);
  const [password, setPassword] = useState("");
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(() => oauthError() ?? takeSessionEndedMessage());
  const [notice, setNotice] = useState<string | null>(null);
  const [resending, setResending] = useState(false);

  const [googleEnabled, setGoogleEnabled] = useState(cachedGoogleSignIn);

  useEffect(() => {
    fetchGoogleSignInEnabled().then((enabled) => {
      // Unknown (offline) keeps the last answer
      if (enabled === null) {
        return;
      }

      setGoogleEnabled(enabled);

      try {
        window.localStorage.setItem(GOOGLE_KEY, enabled ? "on" : "off");
      } catch {
        // Not remembered; asked again next time
      }
    });
  }, []);

  useEffect(() => {
    // Drop Google's error from the address bar once it is shown
    if (window.location.hash.includes("error") || window.location.search.includes("error")) {
      window.history.replaceState(null, "", window.location.pathname);
    }
  }, []);

  function switchMode(next: AuthMode) {
    setMode(next);
    setError(null);
    setNotice(null);
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();

    // A new password must meet Supabase's rules; say so before sending
    const weak = mode === "sign-up" || mode === "reset-password" ? passwordProblem(password) : null;

    if (weak) {
      setError(weak);
      setNotice(null);
      return;
    }

    setSubmitting(true);
    setError(null);
    setNotice(null);

    try {
      if (mode === "sign-up") {
        const { data, error: signUpError } = await supabase.auth.signUp({
          email,
          password,
          options: { emailRedirectTo: window.location.origin },
        });

        if (signUpError) {
          throw signUpError;
        }

        // Supabase answers an existing email with a user that has no
        // identities, and sends nothing; say so instead of "check your email"
        if (data.user && data.user.identities?.length === 0) {
          setMode("sign-in");
          setError("There's already an account with this email. Sign in, continue with Google if you used it before, or reset your password.");
          return;
        }

        // With email confirmation on, the user signs in by clicking the link
        if (!data.session) {
          setMode("check-email");
        }
      }

      if (mode === "sign-in") {
        const { error: signInError } =
          await supabase.auth.signInWithPassword({ email, password });

        if (signInError) {
          throw signInError;
        }
      }

      if (mode === "forgot-password") {
        const { error: resetError } =
          await supabase.auth.resetPasswordForEmail(email, {
            redirectTo: window.location.origin,
          });

        if (resetError) {
          throw resetError;
        }

        setNotice("If that email has an account, a reset link is on its way.");
      }

      if (mode === "reset-password") {
        const { error: updateError } = await supabase.auth.updateUser({
          password,
        });

        if (updateError) {
          throw updateError;
        }

        onPasswordReset();
      }
    } catch (err) {
      setError(
        err instanceof Error && err.message
          ? friendlyError(err.message)
          : "Something went wrong. Please try again."
      );
    } finally {
      setSubmitting(false);
    }
  }

  async function resendConfirmation() {
    setResending(true);
    setError(null);
    setNotice(null);

    const { error: resendError } = await supabase.auth.resend({
      type: "signup",
      email,
      options: { emailRedirectTo: window.location.origin },
    });

    setResending(false);

    if (resendError) {
      setError(friendlyError(resendError.message));
    } else {
      setNotice("Sent. Check your inbox and spam folder.");
    }
  }

  if (mode === "check-email") {
    return (
      <div className="auth-shell" role="main">
        <div className="auth-card">
          <div className="auth-brand">
            <div className="brand-mark">C</div>
            <strong>Clerova</strong>
          </div>

          <h1>Check your email</h1>
          <p className="auth-description">
            We sent a link to <strong>{email}</strong>. Click it to confirm
            your account and you'll go straight to setting up your workspace.
          </p>
          <p className="auth-description">
            It usually arrives within a minute. If not, check your spam folder.
          </p>

          {error && <p className="action-error">{error}</p>}
          {notice && <p className="request-success">{notice}</p>}

          <div className="auth-links auth-links-stack">
            <button type="button" onClick={resendConfirmation} disabled={resending}>
              {resending ? "Sending..." : "Send the link again"}
            </button>
            <button type="button" onClick={() => switchMode("sign-up")}>
              Use a different email
            </button>
            {/* Confirmed on another device: this tab can't tell */}
            <button type="button" onClick={() => switchMode("sign-in")}>
              Already confirmed? Sign in
            </button>
          </div>
        </div>
      </div>
    );
  }

  const copy = {
    "check-email": { title: "", description: "", submit: "" },
    "sign-up": {
      title: "Create your account",
      // With trucking open at sign-up, the wording fits both kinds of business
      description: !TRUCKING_ENABLED || industry === "PROPERTY_MANAGEMENT"
        ? "Turn your property requests inbox into organized work, with replies ready for you to approve. 14 days free, and you can cancel anytime before it ends."
        : industry === "TRUCKING"
          ? "Turn your rate cons and broker emails into organized loads, with replies ready for you to approve. 14 days free, and you can cancel anytime before it ends."
          : "For property managers and trucking companies: turn the emails in your inbox into organized work, with replies ready for you to approve. You'll choose yours in the next step. 14 days free, and you can cancel anytime before it ends.",
      submit: "Create account",
    },
    "sign-in": {
      title: "Welcome back",
      description: "Sign in to your Clerova workspace.",
      submit: "Sign in",
    },
    "forgot-password": {
      title: "Reset your password",
      description: "We'll email you a link to choose a new password.",
      submit: "Send reset link",
    },
    "reset-password": {
      title: "Choose a new password",
      description: "Enter a new password for your account.",
      submit: "Update password",
    },
  }[mode];

  const needsEmail = mode !== "reset-password";
  // Trucking can only be picked when trucking sign-ups are open
  const demoFor = TRUCKING_ENABLED ? industry : "PROPERTY_MANAGEMENT";
  const needsPassword = mode !== "forgot-password";
  const offersGoogle = googleEnabled && (mode === "sign-up" || mode === "sign-in");

  return (
    <div className="auth-shell" role="main">
      {(mode === "sign-up" || mode === "sign-in") &&
        (demoFor === null ? (
          // Not known which kind of business: offer both demos
          <div className="auth-demo auth-demo-two">
            <span>
              <strong>Just looking around?</strong> Try Clerova with sample data. No sign-up. Pick a demo:
            </span>
            <span className="auth-demo-choices">
              <a className="auth-demo-button" href="/demo/">
                Property management
              </a>
              <a className="auth-demo-button" href="/demo/trucking/">
                Trucking
              </a>
            </span>
          </div>
        ) : (
          <a className="auth-demo" href={demoFor === "TRUCKING" ? "/demo/trucking/" : "/demo/"}>
            <span>
              <strong>Just looking around?</strong> Try Clerova with sample data.
              No sign-up.
            </span>
            <span className="auth-demo-button">Try the demo</span>
          </a>
        ))}

      <div className="auth-card">
        <div className="auth-brand">
          <div className="brand-mark">C</div>
          <strong>Clerova</strong>
        </div>

        <h1>{copy.title}</h1>
        <p className="auth-description">{copy.description}</p>

        {offersGoogle && (
          <>
            <GoogleSignInButton
              mode={mode === "sign-in" ? "sign-in" : "sign-up"}
              disabled={submitting}
              onError={setError}
            />
            <p className="auth-divider">
              <span>or use your email</span>
            </p>
          </>
        )}

        <form className="auth-form" onSubmit={handleSubmit}>
          {needsEmail && (
            <label>
              Email
              <input
                type="email"
                autoComplete="email"
                required
                value={email}
                onChange={(event) => setEmail(event.target.value)}
                disabled={submitting}
              />
            </label>
          )}

          {needsPassword && (
            <label>
              Password
              <input
                type="password"
                autoComplete={
                  mode === "sign-in" ? "current-password" : "new-password"
                }
                required
                // Arriving from the website with the email filled in
                autoFocus={mode === "sign-up" && prefilledEmail() !== ""}
                minLength={mode === "sign-in" ? undefined : MIN_PASSWORD_LENGTH}
                value={password}
                onChange={(event) => setPassword(event.target.value)}
                disabled={submitting}
              />
              {mode !== "sign-in" && (
                <span className="auth-hint">{PASSWORD_HINT}</span>
              )}
            </label>
          )}

          {error && <p className="action-error">{error}</p>}
          {notice && <p className="request-success">{notice}</p>}

          {mode === "sign-in" && error?.startsWith("Please confirm your email") && (
            <button
              type="button"
              className="secondary-action-button"
              onClick={resendConfirmation}
              disabled={resending}
            >
              {resending ? "Sending..." : "Send the confirmation link again"}
            </button>
          )}

          <button
            type="submit"
            className="primary-button auth-submit"
            disabled={submitting}
          >
            {submitting ? "Please wait..." : copy.submit}
          </button>

          {mode === "sign-up" && (
            <p className="auth-legal">
              By creating an account, you agree to the{" "}
              <a href="https://clerova-ai.com/terms" target="_blank" rel="noreferrer">
                Terms of Service
              </a>{" "}
              and{" "}
              <a href="https://clerova-ai.com/privacy" target="_blank" rel="noreferrer">
                Privacy Policy
              </a>
              .
            </p>
          )}
        </form>

        <div className="auth-links">
          {mode === "sign-up" && (
            <span>
              Already have an account?{" "}
              <button type="button" onClick={() => switchMode("sign-in")}>
                Sign in
              </button>
            </span>
          )}

          {mode === "sign-in" && (
            <>
              <span>
                New to Clerova?{" "}
                <button type="button" onClick={() => switchMode("sign-up")}>
                  Sign up
                </button>
              </span>

              <button
                type="button"
                onClick={() => switchMode("forgot-password")}
              >
                Forgot password?
              </button>
            </>
          )}

          {mode === "forgot-password" && (
            <button type="button" onClick={() => switchMode("sign-in")}>
              Back to sign in
            </button>
          )}
        </div>
      </div>
    </div>
  );
}
