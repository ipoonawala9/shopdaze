import { describe, expect, it } from "vitest";
import { contentSecurityPolicy, securityHeaders } from "./security-headers";

function directives(policy: string): Map<string, string> {
  return new Map(
    policy.split(";").map((d) => d.trim()).filter(Boolean).map((d) => {
      const [name, ...values] = d.split(/\s+/);
      return [name, values.join(" ")];
    }),
  );
}

describe("security headers", () => {
  it("cspLocksDownEverythingButTheShopsOwnHosts", () => {
    const d = directives(contentSecurityPolicy({ dev: false }));
    expect(d.get("default-src")).toBe("'self'");
    expect(d.get("script-src")).toBe("'self' 'unsafe-inline' https://checkout.razorpay.com");
    expect(d.get("style-src")).toBe("'self' 'unsafe-inline'");
    expect(d.get("img-src")).toBe("'self' data: blob: https://res.cloudinary.com");
    expect(d.get("media-src")).toBe("'self' https://res.cloudinary.com");
    expect(d.get("connect-src")).toBe("'self' https://api.cloudinary.com https://*.razorpay.com");
    expect(d.get("frame-src")).toBe("https://api.razorpay.com https://checkout.razorpay.com");
    expect(d.get("font-src")).toBe("'self' data:");
    expect(d.get("object-src")).toBe("'none'");
    expect(d.get("base-uri")).toBe("'self'");
    expect(d.get("form-action")).toBe("'self'");
    expect(d.get("frame-ancestors")).toBe("'none'");
    expect(d.has("upgrade-insecure-requests")).toBe(true);
  });

  it("devAllowsEvalForFastRefresh", () => {
    const dev = directives(contentSecurityPolicy({ dev: true }));
    expect(dev.get("script-src")).toContain("'unsafe-eval'");
    expect(dev.has("upgrade-insecure-requests")).toBe(false);
    expect(directives(contentSecurityPolicy({ dev: false })).get("script-src")).not.toContain("'unsafe-eval'");
  });

  it("headersIncludeHsts", () => {
    const h = new Map(securityHeaders({ dev: false }).map(({ key, value }) => [key, value]));
    expect(h.get("Strict-Transport-Security")).toBe("max-age=63072000; includeSubDomains");
    expect(h.get("Content-Security-Policy")).toBe(contentSecurityPolicy({ dev: false }));
    expect(h.get("X-Content-Type-Options")).toBe("nosniff");
    expect(h.get("Referrer-Policy")).toBe("strict-origin-when-cross-origin");
    expect(h.get("X-Frame-Options")).toBe("DENY");
    expect(h.get("Permissions-Policy")).toBe("camera=(), microphone=(), geolocation=(), payment=(self)");
  });
});
