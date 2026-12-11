"use client";

import { useEffect, useState, useCallback } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { getUser } from "@/lib/auth";
import toast from "react-hot-toast";
import {
  Handshake,
  CheckCircle2,
  Ban,
  ArrowLeft,
  Clock,
  Inbox,
  AlertTriangle,
} from "lucide-react";

type Authorization = {
  id: string;
  resaleRequestId: string;
  supplierProductId: string;
  supplierProductName?: string;
  supplierProductImage?: string;
  supplierProductPrice?: number;
  sellerUserId: string;
  sellerDisplayName?: string;
  sellerEmail?: string;
  supplierUserId: string;
  grantedAt: string;
  active: boolean;
  revokedAt?: string;
  revokeReason?: string;
  createdAt: string;
};

const FALLBACK_IMAGE = "/Products/product_1.jpg";

function resolveImage(src?: string | null): string {
  const val = String(src ?? "").trim();
  if (!val) return FALLBACK_IMAGE;
  if (/^https?:\/\//i.test(val) || val.startsWith("/") || val.startsWith("/Products/")) {
    return val;
  }
  return FALLBACK_IMAGE;
}

export default function SupplierPartnershipsPage() {
  const router = useRouter();
  const [authorizations, setAuthorizations] = useState<Authorization[]>([]);
  const [loading, setLoading] = useState(true);
  const [activeOnly, setActiveOnly] = useState(false);

  // Revoke modal state
  const [selectedAuth, setSelectedAuth] = useState<Authorization | null>(null);
  const [revokeReason, setRevokeReason] = useState("");
  const [revoking, setRevoking] = useState(false);

  const loadData = useCallback(async () => {
    try {
      setLoading(true);
      const url = `/api/v1/supplier/resale/authorizations?activeOnly=${activeOnly}&size=100`;
      const res = await fetch(url, { cache: "no-store" });
      if (!res.ok) {
        if (res.status === 401) {
          router.replace("/login");
          return;
        }
        throw new Error("Failed to load seller partnerships");
      }
      const data = await res.json();
      setAuthorizations(data?.content ?? (Array.isArray(data) ? data : []));
    } catch (err: unknown) {
      toast.error(err instanceof Error ? err.message : "Error loading data");
    } finally {
      setLoading(false);
    }
  }, [activeOnly, router]);

  useEffect(() => {
    const user = getUser();
    if (!user) {
      router.replace("/login");
      return;
    }
    loadData();
  }, [loadData, router]);

  const openRevokeModal = (auth: Authorization) => {
    setSelectedAuth(auth);
    setRevokeReason("");
  };

  const handleRevoke = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selectedAuth) return;

    if (!revokeReason.trim()) {
      toast.error("A reason is mandatory when revoking authorization");
      return;
    }

    try {
      setRevoking(true);
      const res = await fetch(`/api/v1/supplier/resale/authorizations/${selectedAuth.id}/revoke`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ reason: revokeReason.trim() }),
      });
      const data = await res.json();
      if (!res.ok) {
        throw new Error(data?.message || data?.error || "Failed to revoke authorization");
      }
      toast.success("Resale authorization revoked");
      setSelectedAuth(null);
      loadData();
    } catch (err: unknown) {
      toast.error(err instanceof Error ? err.message : "Revocation failed");
    } finally {
      setRevoking(false);
    }
  };

  return (
    <div className="min-h-screen bg-neutral-50/50 py-8 px-4 sm:px-6 lg:px-8">
      <div className="max-w-6xl mx-auto space-y-6">
        {/* Navigation & Header */}
        <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4 border-b border-neutral-200 pb-4">
          <div>
            <Link
              href="/supplier/dashboard"
              className="inline-flex items-center gap-1.5 text-xs font-medium text-neutral-500 hover:text-neutral-900 transition-colors"
            >
              <ArrowLeft size={14} /> Back to Supplier Dashboard
            </Link>
            <h1 className="text-xl font-semibold text-neutral-900 tracking-tight mt-1">Authorized Seller Partnerships</h1>
            <p className="text-xs text-neutral-500 mt-0.5">Sellers granted rights to distribute your wholesale products.</p>
          </div>
          <div className="flex items-center gap-2">
            <Link
              href="/supplier/resale-requests"
              className="inline-flex items-center gap-1.5 px-3 py-1.5 bg-neutral-900 text-white rounded-md text-xs font-medium hover:bg-neutral-800 transition-colors"
            >
              <Inbox size={14} /> Inbound Resale Proposals
            </Link>
          </div>
        </div>

        {/* Filter Bar */}
        <div className="bg-white p-3 rounded-lg border border-neutral-200 flex items-center justify-between">
          <div className="flex items-center gap-3">
            <label className="inline-flex items-center gap-2 text-xs font-medium text-neutral-700 cursor-pointer">
              <input
                type="checkbox"
                checked={activeOnly}
                onChange={(e) => setActiveOnly(e.target.checked)}
                className="rounded border-neutral-300 text-neutral-900 focus:ring-neutral-900 h-4 w-4"
              />
              Show Active Partnerships Only
            </label>
          </div>
          <span className="text-xs text-neutral-500 font-medium">Total: {authorizations.length}</span>
        </div>

        {/* Partnerships List */}
        {loading ? (
          <div className="py-16 text-center text-xs text-neutral-500">Loading partnerships...</div>
        ) : authorizations.length === 0 ? (
          <div className="bg-white rounded-lg border border-dashed border-neutral-300 py-16 text-center px-4">
            <Handshake size={32} className="mx-auto text-neutral-300 mb-2" />
            <h3 className="text-sm font-semibold text-neutral-800">No seller partnerships</h3>
            <p className="text-xs text-neutral-500 max-w-md mx-auto mt-1 mb-4">
              {activeOnly
                ? "No active partnerships found. Uncheck the active filter to view historical records."
                : "No partnerships created yet. Approve incoming resale proposals to grant seller rights."}
            </p>
            <Link
              href="/supplier/resale-requests"
              className="inline-flex items-center gap-1.5 px-3 py-1.5 bg-neutral-900 text-white text-xs font-medium rounded-md hover:bg-neutral-800 transition-colors"
            >
              Review Incoming Requests
            </Link>
          </div>
        ) : (
          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
            {authorizations.map((auth) => (
              <div
                key={auth.id}
                className="bg-white rounded-lg border border-neutral-200 p-4 space-y-3 flex flex-col justify-between hover:border-neutral-300 transition-colors"
              >
                <div className="flex items-start gap-3">
                  <img
                    src={resolveImage(auth.supplierProductImage)}
                    alt={auth.supplierProductName || auth.supplierProductId}
                    className="w-14 h-14 object-cover rounded border border-neutral-200 bg-neutral-50 shrink-0"
                    onError={(e) => {
                      (e.target as HTMLImageElement).src = FALLBACK_IMAGE;
                    }}
                  />
                  <div className="flex-1 min-w-0">
                    <div className="flex items-center justify-between gap-2">
                      <h3 className="font-medium text-xs text-neutral-900 truncate">
                        {auth.supplierProductName || auth.supplierProductId}
                      </h3>
                      {auth.active ? (
                        <span className="inline-flex items-center gap-1 text-[10px] font-semibold text-neutral-900 bg-neutral-100 border border-neutral-200 px-2 py-0.5 rounded">
                          <CheckCircle2 size={10} /> Active
                        </span>
                      ) : (
                        <span className="inline-flex items-center gap-1 text-[10px] font-semibold text-neutral-500 bg-neutral-100 border border-neutral-200 px-2 py-0.5 rounded">
                          <Ban size={10} /> Revoked
                        </span>
                      )}
                    </div>
                    <p className="text-[11px] text-neutral-400 font-mono mt-0.5">SKU ID: {auth.supplierProductId}</p>
                    <p className="text-xs text-neutral-600 mt-1">
                      Authorized Seller: <strong className="text-neutral-800">{auth.sellerDisplayName || auth.sellerEmail || "Seller"}</strong>
                    </p>
                    <p className="text-[11px] text-neutral-400 mt-0.5">
                      Granted: {new Date(auth.grantedAt).toLocaleDateString()}
                    </p>
                  </div>
                </div>

                {!auth.active && (
                  <div className="p-2.5 bg-neutral-50 border border-neutral-200 rounded text-xs text-neutral-700">
                    <p>
                      <strong>Revoked on:</strong> {auth.revokedAt ? new Date(auth.revokedAt).toLocaleDateString() : "N/A"}
                    </p>
                    {auth.revokeReason && (
                      <p className="mt-0.5">
                        <strong>Reason:</strong> {auth.revokeReason}
                      </p>
                    )}
                  </div>
                )}

                <div className="pt-2 border-t border-neutral-100 flex items-center justify-between">
                  <span className="text-[11px] text-neutral-400">
                    Auth ID: <span className="font-mono">{auth.id.slice(0, 8)}...</span>
                  </span>

                  {auth.active ? (
                    <button
                      onClick={() => openRevokeModal(auth)}
                      className="inline-flex items-center gap-1 px-2.5 py-1 border border-neutral-300 text-xs font-medium text-neutral-700 rounded hover:bg-neutral-100 transition-colors"
                    >
                      <Ban size={13} /> Revoke Authorization
                    </button>
                  ) : (
                    <span className="text-xs text-neutral-400 italic">Terminated</span>
                  )}
                </div>
              </div>
            ))}
          </div>
        )}

        {/* Revoke Modal */}
        {selectedAuth && (
          <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/40 backdrop-blur-xs p-4">
            <div className="bg-white rounded-lg border border-neutral-200 shadow-lg max-w-md w-full p-5 space-y-4">
              <div className="border-b border-neutral-100 pb-2">
                <div className="flex items-center gap-2 text-neutral-900 mb-1">
                  <AlertTriangle size={18} />
                  <h3 className="text-sm font-semibold">Revoke Resale Authorization</h3>
                </div>
                <p className="text-xs text-neutral-500">
                  This will immediately deactivate the seller&apos;s storefront listing for &quot;
                  {selectedAuth.supplierProductName || selectedAuth.supplierProductId}&quot;.
                </p>
              </div>

              <form onSubmit={handleRevoke} className="space-y-3">
                <div>
                  <label className="block text-xs font-medium text-neutral-700 mb-1">
                    Revocation Reason <span className="text-rose-600">*</span>
                  </label>
                  <textarea
                    rows={3}
                    required
                    value={revokeReason}
                    onChange={(e) => setRevokeReason(e.target.value)}
                    placeholder="e.g. Discontinued production, supply contract expired, or pricing realignment"
                    className="w-full text-xs rounded border border-neutral-300 p-2 text-neutral-900 focus:outline-none focus:ring-1 focus:ring-neutral-900"
                  />
                </div>

                <div className="flex items-center justify-end gap-2 pt-2 border-t border-neutral-100">
                  <button
                    type="button"
                    onClick={() => setSelectedAuth(null)}
                    disabled={revoking}
                    className="px-3 py-1.5 rounded border border-neutral-300 text-xs font-medium text-neutral-700 hover:bg-neutral-50 transition-colors"
                  >
                    Cancel
                  </button>
                  <button
                    type="submit"
                    disabled={revoking}
                    className="px-3 py-1.5 rounded bg-neutral-900 text-white text-xs font-medium hover:bg-neutral-800 transition-colors disabled:opacity-50"
                  >
                    {revoking ? "Revoking..." : "Confirm Revocation"}
                  </button>
                </div>
              </form>
            </div>
          </div>
        )}
      </div>
    </div>
  );
}
