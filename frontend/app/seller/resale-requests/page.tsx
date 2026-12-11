"use client";

import { useEffect, useState, useCallback } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { getUser } from "@/lib/auth";
import toast from "react-hot-toast";
import {
  Clock,
  CheckCircle2,
  XCircle,
  Ban,
  Filter,
  ArrowLeft,
  Eye,
  Handshake,
  Inbox,
  Plus,
} from "lucide-react";

type ResaleRequest = {
  id: string;
  supplierProductId: string;
  supplierProductName?: string;
  supplierProductImage?: string;
  supplierProductPrice?: number;
  sellerUserId: string;
  sellerDisplayName?: string;
  supplierUserId: string;
  supplierDisplayName?: string;
  proposalMessage?: string;
  proposedRetailPrice?: number;
  status: "PENDING" | "APPROVED" | "REJECTED" | "CANCELLED";
  reviewerNote?: string;
  reviewedAt?: string;
  cancelledAt?: string;
  cancelReason?: string;
  createdAt: string;
  initialAllocationQuantity?: number;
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

export default function SellerResaleRequestsPage() {
  const router = useRouter();
  const [requests, setRequests] = useState<ResaleRequest[]>([]);
  const [loading, setLoading] = useState(true);
  const [statusFilter, setStatusFilter] = useState<string>("ALL");
  const [cancellingId, setCancellingId] = useState<string | null>(null);
  const [cancelReason, setCancelReason] = useState("");
  const [showCancelModal, setShowCancelModal] = useState(false);

  const loadRequests = useCallback(async () => {
    try {
      setLoading(true);
      const url =
        statusFilter === "ALL"
          ? "/api/v1/seller/resale/requests?size=100"
          : `/api/v1/seller/resale/requests?status=${statusFilter}&size=100`;

      const res = await fetch(url, { cache: "no-store" });
      if (!res.ok) {
        if (res.status === 401) {
          router.replace("/login");
          return;
        }
        throw new Error("Failed to load resale requests");
      }
      const data = await res.json();
      const content = data?.content ?? (Array.isArray(data) ? data : []);
      setRequests(content);
    } catch (err: unknown) {
      toast.error(err instanceof Error ? err.message : "Error loading requests");
    } finally {
      setLoading(false);
    }
  }, [router, statusFilter]);

  useEffect(() => {
    const user = getUser();
    if (!user) {
      router.replace("/login");
      return;
    }
    loadRequests();
  }, [loadRequests, router]);

  const handleOpenCancel = (id: string) => {
    setCancellingId(id);
    setCancelReason("");
    setShowCancelModal(true);
  };

  const handleConfirmCancel = async () => {
    if (!cancellingId) return;
    try {
      const query = cancelReason.trim() ? `?reason=${encodeURIComponent(cancelReason.trim())}` : "";
      const res = await fetch(`/api/v1/seller/resale/requests/${cancellingId}${query}`, {
        method: "DELETE",
      });
      const data = await res.json();
      if (!res.ok) {
        throw new Error(data?.message || data?.error || "Failed to cancel request");
      }
      toast.success("Request cancelled successfully");
      setShowCancelModal(false);
      setCancellingId(null);
      loadRequests();
    } catch (err: unknown) {
      toast.error(err instanceof Error ? err.message : "Error cancelling request");
    }
  };

  const statusBadge = (s: string) => {
    switch (s) {
      case "PENDING":
        return (
          <span className="inline-flex items-center gap-1 text-[10px] font-semibold text-neutral-800 bg-neutral-100 border border-neutral-300 px-2 py-0.5 rounded">
            <Clock size={10} /> Pending Supplier Decision
          </span>
        );
      case "APPROVED":
        return (
          <span className="inline-flex items-center gap-1 text-[10px] font-semibold text-neutral-900 bg-neutral-200 border border-neutral-300 px-2 py-0.5 rounded">
            <CheckCircle2 size={10} /> Approved
          </span>
        );
      case "REJECTED":
        return (
          <span className="inline-flex items-center gap-1 text-[10px] font-semibold text-neutral-700 bg-neutral-100 border border-neutral-200 px-2 py-0.5 rounded">
            <XCircle size={10} /> Rejected
          </span>
        );
      case "CANCELLED":
        return (
          <span className="inline-flex items-center gap-1 text-[10px] font-semibold text-neutral-500 bg-neutral-100 border border-neutral-200 px-2 py-0.5 rounded">
            <Ban size={10} /> Cancelled
          </span>
        );
      default:
        return (
          <span className="inline-flex items-center px-2 py-0.5 text-[10px] font-medium bg-neutral-100 text-neutral-600 rounded">
            {s}
          </span>
        );
    }
  };

  return (
    <div className="min-h-screen bg-neutral-50/50 py-8 px-4 sm:px-6 lg:px-8">
      <div className="max-w-6xl mx-auto space-y-6">
        {/* Navigation & Header */}
        <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4 border-b border-neutral-200 pb-4">
          <div>
            <Link
              href="/seller/dashboard"
              className="inline-flex items-center gap-1.5 text-xs font-medium text-neutral-500 hover:text-neutral-900 transition-colors"
            >
              <ArrowLeft size={14} /> Back to Seller Dashboard
            </Link>
            <h1 className="text-xl font-semibold text-neutral-900 tracking-tight mt-1">My Resale Proposals</h1>
            <p className="text-xs text-neutral-500 mt-0.5">Track requests sent to suppliers for product distribution rights.</p>
          </div>
          <div className="flex items-center gap-2">
            <Link
              href="/seller/supplier-catalog"
              className="inline-flex items-center gap-1.5 px-3 py-1.5 bg-neutral-900 rounded-md text-xs font-medium text-white hover:bg-neutral-800 transition-colors"
            >
              <Plus size={14} /> Browse Supplier Catalog
            </Link>
          </div>
        </div>

        {/* Filter Bar */}
        <div className="bg-white p-3 rounded-lg border border-neutral-200 flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-2">
            <Filter size={14} className="text-neutral-400" />
            <span className="text-[11px] font-semibold text-neutral-600 uppercase tracking-wider">Status:</span>
            {["ALL", "PENDING", "APPROVED", "REJECTED", "CANCELLED"].map((st) => (
              <button
                key={st}
                onClick={() => setStatusFilter(st)}
                className={`px-2.5 py-1 rounded text-xs font-medium transition-colors ${
                  statusFilter === st
                    ? "bg-neutral-900 text-white"
                    : "bg-neutral-100 text-neutral-600 hover:bg-neutral-200"
                }`}
              >
                {st}
              </button>
            ))}
          </div>
          <span className="text-xs text-neutral-500 font-medium">Total: {requests.length}</span>
        </div>

        {/* Requests List */}
        {loading ? (
          <div className="py-20 text-center text-xs text-neutral-500">
            Loading requests...
          </div>
        ) : requests.length === 0 ? (
          <div className="bg-white rounded-lg border border-dashed border-neutral-300 py-16 text-center px-4">
            <Inbox size={32} className="mx-auto text-neutral-300 mb-2" />
            <h3 className="text-sm font-semibold text-neutral-800">No requests found</h3>
            <p className="text-xs text-neutral-500 max-w-md mx-auto mt-1 mb-4">
              You haven&apos;t submitted any resale requests matching this filter.
            </p>
            <Link
              href="/seller/supplier-catalog"
              className="inline-flex items-center gap-1.5 px-3 py-1.5 bg-neutral-900 text-white text-xs font-medium rounded-md hover:bg-neutral-800 transition-colors"
            >
              Browse Supplier Catalog
            </Link>
          </div>
        ) : (
          <div className="space-y-3">
            {requests.map((r) => (
              <div
                key={r.id}
                className="bg-white rounded-lg border border-neutral-200 p-4 space-y-3 hover:border-neutral-300 transition-colors"
              >
                <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
                  <div className="flex items-center gap-3">
                    <img
                      src={resolveImage(r.supplierProductImage)}
                      alt={r.supplierProductName || r.supplierProductId}
                      className="w-12 h-12 object-cover rounded border border-neutral-200 bg-neutral-50 shrink-0"
                      onError={(e) => {
                        (e.target as HTMLImageElement).src = FALLBACK_IMAGE;
                      }}
                    />
                    <div>
                      <h3 className="font-medium text-xs text-neutral-900">
                        {r.supplierProductName || `Product ${r.supplierProductId}`}
                      </h3>
                      <p className="text-[11px] text-neutral-400 font-mono mt-0.5">ID: {r.supplierProductId}</p>
                      <p className="text-xs text-neutral-600 mt-0.5">
                        Supplier: <strong className="text-neutral-800">{r.supplierDisplayName || "Supplier"}</strong>
                      </p>
                    </div>
                  </div>

                  <div className="flex flex-col sm:items-end gap-1">
                    {statusBadge(r.status)}
                    <span className="text-[11px] text-neutral-400">
                      Submitted: {new Date(r.createdAt).toLocaleDateString()}
                    </span>
                  </div>
                </div>

                {/* Details Section */}
                <div className="grid grid-cols-1 md:grid-cols-3 gap-2.5 p-3 bg-neutral-50 rounded text-xs border border-neutral-100">
                  {r.status === "APPROVED" ? (
                    <div>
                      <span className="text-neutral-500 block">Initial Allocation:</span>
                      <strong className="text-neutral-900 text-xs font-semibold">{r.initialAllocationQuantity ?? "Listing setup"} units</strong>
                    </div>
                  ) : null}
                  <div>
                    <span className="text-neutral-500 block">Proposed Retail Price:</span>
                    <strong className="text-neutral-900 text-xs font-mono">
                      {r.proposedRetailPrice ? `$${Number(r.proposedRetailPrice).toFixed(2)}` : "Not specified"}
                    </strong>
                  </div>
                  <div className="md:col-span-2">
                    <span className="text-neutral-500 block">Proposal Message:</span>
                    <p className="text-neutral-700 italic mt-0.5">
                      {r.proposalMessage ? `"${r.proposalMessage}"` : "No message provided"}
                    </p>
                  </div>
                </div>

                {/* Feedback / Reviewer Section */}
                {r.reviewerNote && (
                  <div
                    className={`p-2.5 rounded text-xs border ${
                      r.status === "APPROVED"
                        ? "bg-neutral-50 border-neutral-200 text-neutral-900"
                        : "bg-neutral-50 border-neutral-300 text-neutral-900"
                    }`}
                  >
                    <strong>Supplier Feedback:</strong> {r.reviewerNote}
                  </div>
                )}

                {r.cancelReason && (
                  <div className="p-2.5 bg-neutral-50 border border-neutral-200 rounded text-xs text-neutral-700">
                    <strong>Cancellation Reason:</strong> {r.cancelReason}
                  </div>
                )}

                {/* Actions */}
                <div className="flex items-center justify-end gap-2 pt-2 border-t border-neutral-100">
                  <Link
                    href={`/seller/resale-requests/${r.id}`}
                    className="inline-flex items-center gap-1 px-2.5 py-1 border border-neutral-300 rounded text-xs font-medium text-neutral-700 hover:bg-neutral-50 transition-colors"
                  >
                    <Eye size={13} /> Full Details
                  </Link>

                  {r.status === "PENDING" && (
                    <button
                      onClick={() => handleOpenCancel(r.id)}
                      className="inline-flex items-center gap-1 px-2.5 py-1 border border-neutral-300 rounded text-xs font-medium text-neutral-700 hover:bg-neutral-100 transition-colors"
                    >
                      <Ban size={13} /> Cancel Request
                    </button>
                  )}

                  {r.status === "APPROVED" && (
                    <Link
                      href="/seller/partnerships"
                      className="inline-flex items-center gap-1 px-2.5 py-1 bg-neutral-900 rounded text-xs font-medium text-white hover:bg-neutral-800 transition-colors"
                    >
                      <Handshake size={13} /> Create Storefront Listing
                    </Link>
                  )}
                </div>
              </div>
            ))}
          </div>
        )}

        {/* Modal: Cancel Request Confirmation */}
        {showCancelModal && (
          <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/40 backdrop-blur-xs p-4">
            <div className="bg-white rounded-lg border border-neutral-200 shadow-lg max-w-md w-full p-5 space-y-4">
              <div className="border-b border-neutral-100 pb-2">
                <h3 className="text-sm font-semibold text-neutral-900">Cancel Resale Request</h3>
                <p className="text-xs text-neutral-500 mt-0.5">
                  Are you sure you want to withdraw this proposal? The supplier will no longer review it.
                </p>
              </div>

              <div>
                <label className="block text-xs font-medium text-neutral-700 mb-1">
                  Reason for Cancellation (Optional)
                </label>
                <textarea
                  value={cancelReason}
                  onChange={(e) => setCancelReason(e.target.value)}
                  placeholder="e.g. Changed catalog plans or agreed on alternative terms"
                  rows={3}
                  className="w-full text-xs rounded border border-neutral-300 p-2 text-neutral-900 focus:outline-none focus:ring-1 focus:ring-neutral-900"
                />
              </div>

              <div className="flex items-center justify-end gap-2 pt-2 border-t border-neutral-100">
                <button
                  type="button"
                  onClick={() => setShowCancelModal(false)}
                  className="px-3 py-1.5 rounded border border-neutral-300 text-xs font-medium text-neutral-700 hover:bg-neutral-50 transition-colors"
                >
                  Keep Request
                </button>
                <button
                  type="button"
                  onClick={handleConfirmCancel}
                  className="px-3 py-1.5 rounded bg-neutral-900 text-white text-xs font-medium hover:bg-neutral-800 transition-colors"
                >
                  Confirm Cancellation
                </button>
              </div>
            </div>
          </div>
        )}
      </div>
    </div>
  );
}
