package com.uday.jobs.tenant;

/** The current request's tenant, bound to the request thread (Java's counterpart of Python contextvars). */
public final class TenantContext {
    private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();

    private TenantContext() {}

    public static void set(String tenantId) { CURRENT.set(tenantId); }

    public static void clear() { CURRENT.remove(); }

    public static String require() {
        String tenant = CURRENT.get();
        if (tenant == null) {
            throw new IllegalStateException("No tenant bound to this thread");
        }
        return tenant;
    }
}
