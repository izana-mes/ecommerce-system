"use client";

import { useCallback, useEffect, useState } from "react";
import Link from "next/link";
import toast from "react-hot-toast";
import { getUser } from "@/lib/auth";
import RoleAssistantLauncher from "@/components/management/RoleAssistantLauncher";
import AgentConsole from "@/components/ai/AgentConsole";
import {
  AlertTriangle,
  Package,
  Layers,
  DollarSign,
  Inbox,
  Handshake,
  UploadCloud,
  ChevronRight,
  ArrowUpRight,
  CheckCircle2,
  Clock,
  ShieldCheck,
  Factory,
} from "lucide-react";

type TopProduct = { productId: string; productName: string; soldQty: number; revenue: number };

type RestockSuggestion = {
  productId: string;
  productName: string;
  stockQuantity: number;
  soldLast30Days: number;
  daysOfCover: number;
  urgency: "critical" | "high" | "medium" | "watch";
};

type DashboardData = {
  totalRevenue: number;
  totalOrders: number;
  cancelledOrders: number;
  cancelRate: number;
  totalProducts: number;
  lowStockCount: number;
  outOfStockCount: number;
  avgStockPerProduct: number;
  availableBalance: number;
  pendingBalance: number;
  topSellingProducts: TopProduct[];
  restockSuggestions: RestockSuggestion[];
};

type ResaleStats = {
  pendingRequests: number;
  activePartnerships: number;
};

type ModerationStats = {
  pendingApproval: number;
  approved: number;
};

type ProductOpsStats = {
  products: number;
  active: number;
  resale: number;
  allocated: number;
  unallocated: number;
};

function UrgencyBadge({ urgency }: { urgency: RestockSuggestion["urgency"] }) {
  switch (urgency) {
    case "critical":
      return (
        <span className="inline-flex items-center px-2 py-0.5 rounded text-[10px] font-semibold bg-neutral-900 text-white">
          Critical
        </span>
      );
    case "high":
      return (
        <span className="inline-flex items-center px-2 py-0.5 rounded text-[10px] font-medium bg-neutral-200 text-neutral-900 border border-neutral-300">
          High
        </span>
      );
    case "medium":
      return (
        <span className="inline-flex items-center px-2 py-0.5 rounded text-[10px] font-medium bg-neutral-100 text-neutral-700 border border-neutral-200">
          Medium
        </span>
      );
    default:
      return (
        <span className="inline-flex items-center px-2 py-0.5 rounded text-[10px] font-medium bg-white text-neutral-600 border border-neutral-200">
          Watch
        </span>
      );
  }
}

export default function SupplierDashboardPage() {
  const token = getUser();
  const [data, setData] = useState<DashboardData | null>(null);
  const [resaleStats, setResaleStats] = useState<ResaleStats>({ pendingRequests: 0, activePartnerships: 0 });
  const [modStats, setModStats] = useState<ModerationStats>({ pendingApproval: 0, approved: 0 });
  const [productOps, setProductOps] = useState<ProductOpsStats>({
    products: 0,
    active: 0,
    resale: 0,
    allocated: 0,
    unallocated: 0,
  });
  const [loading, setLoading] = useState(true);
  const [operatingMode, setOperatingMode] = useState<"SUPPLY_ONLY" | "SUPPLY_AND_SELL">("SUPPLY_ONLY");
  const [savingMode, setSavingMode] = useState(false);

  const fetchDashboard = useCallback(async () => {
    if (!token) return;
    try {
      const response = await fetch("/api/v1/supplier/dashboard?days=30&lowStockThreshold=8", {
        headers: {},
      });
      const res = await response.json();
      if (!response.ok) throw new Error(res?.message || "Failed to load supplier dashboard");
      setData(res.data);
    } catch (error: unknown) {
      toast.error(error instanceof Error ? error.message : "Failed to load supplier dashboard");
    } finally {
      setLoading(false);
    }
  }, [token]);

  const fetchAuxiliary = useCallback(async () => {
    if (!token) return;
    try {
      // 1. Resale requests to supplier
      const reqRes = await fetch("/api/v1/supplier/resale/requests");
      if (reqRes.ok) {
        const reqData = await reqRes.json();
        const items = Array.isArray(reqData?.content)
          ? reqData.content
          : Array.isArray(reqData?.data)
          ? reqData.data
          : Array.isArray(reqData)
          ? reqData
          : [];
        const pendingCount = items.filter((x: { status?: string }) => x.status === "PENDING").length;
        setResaleStats((prev) => ({ ...prev, pendingRequests: pendingCount }));
      }

      // 2. Resale authorizations
      const authRes = await fetch("/api/v1/supplier/resale/authorizations");
      if (authRes.ok) {
        const authData = await authRes.json();
        const items = Array.isArray(authData?.content)
          ? authData.content
          : Array.isArray(authData?.data)
          ? authData.data
          : Array.isArray(authData)
          ? authData
          : [];
        const activeCount = items.filter((x: { active?: boolean }) => x.active !== false).length;
        setResaleStats((prev) => ({ ...prev, activePartnerships: activeCount }));
      }

      // 3. Product moderation
      const modRes = await fetch("/api/products/change-requests/mine");
      if (modRes.ok) {
        const modData = await modRes.json();
        const items = Array.isArray(modData) ? modData : modData?.data || [];
        const p = items.filter((x: { status?: string }) => x.status === "PENDING").length;
        const app = items.filter((x: { status?: string }) => x.status === "APPROVED").length;
        setModStats({ pendingApproval: p, approved: app });
      }

      const [offerRes, allocationRes] = await Promise.all([
        fetch("/api/v1/supplier/products/mine"),
        fetch("/api/v1/supplier/resale/allocations"),
      ]);
      if (offerRes.ok && allocationRes.ok) {
        const offers = await offerRes.json();
        const allocations = await allocationRes.json();
        const offerRows = Array.isArray(offers) ? offers : [];
        const allocationRows = Array.isArray(allocations) ? allocations : [];
        const byProduct = new Map<string, number>();
        allocationRows.forEach((a: { productId: string; allocated: number; sold: number }) =>
          byProduct.set(a.productId, (byProduct.get(a.productId) || 0) + Math.max(0, a.allocated - a.sold))
        );
        setProductOps({
          products: offerRows.length,
          active: offerRows.filter((o: { approved: boolean; available: boolean }) => o.approved && o.available).length,
          resale: offerRows.filter((o: { allowResale?: boolean }) => o.allowResale).length,
          allocated: allocationRows.reduce((s: number, a: { allocated: number }) => s + a.allocated, 0),
          unallocated: offerRows.reduce(
            (s: number, o: { productId: string; stockQuantity: number; reservedQuantity: number }) =>
              s + Math.max(0, o.stockQuantity - o.reservedQuantity - (byProduct.get(o.productId) || 0)),
            0
          ),
        });
      }
    } catch {
      // Non-blocking auxiliary fetch
    }
  }, [token]);

  useEffect(() => {
    void fetchDashboard();
    void fetchAuxiliary();
    fetch("/api/v1/supplier/resale/operating-mode", { cache: "no-store" })
      .then(async (r) => {
        if (r.ok) {
          const body = await r.json();
          setOperatingMode(body.operatingMode || "SUPPLY_ONLY");
        }
      })
      .catch(() => undefined);
  }, [fetchDashboard, fetchAuxiliary]);

  const changeOperatingMode = async (mode: "SUPPLY_ONLY" | "SUPPLY_AND_SELL") => {
    setSavingMode(true);
    try {
      const response = await fetch("/api/v1/supplier/resale/operating-mode", {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ operatingMode: mode }),
      });
      if (!response.ok) throw new Error("Could not save Supplier operating mode");
      setOperatingMode(mode);
      toast.success("Operating mode updated");
    } catch (error) {
      toast.error(error instanceof Error ? error.message : "Could not save mode");
    } finally {
      setSavingMode(false);
    }
  };

  const hasActionRequired =
    resaleStats.pendingRequests > 0 || (data && data.outOfStockCount > 0) || modStats.pendingApproval > 0;

  return (
    <div className="max-w-6xl mx-auto px-4 sm:px-6 py-8 space-y-6">
      {/* ── Operating Mode Settings ── */}
      <section className="rounded-lg border border-neutral-200 bg-white p-4 flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
        <div>
          <h2 className="text-sm font-semibold text-neutral-900">Supplier Operating Mode</h2>
          <p className="text-xs text-neutral-500 mt-0.5">
            Direct retail storefront presence is opt-in and separate from your wholesale supply catalog.
          </p>
        </div>
        <select
          aria-label="Supplier operating mode"
          disabled={savingMode}
          value={operatingMode}
          onChange={(e) => void changeOperatingMode(e.target.value as "SUPPLY_ONLY" | "SUPPLY_AND_SELL")}
          className="rounded-md border border-neutral-300 bg-white px-3 py-1.5 text-xs font-medium text-neutral-800 focus:outline-none focus:ring-1 focus:ring-neutral-900"
        >
          <option value="SUPPLY_ONLY">Supply Only (Wholesale / Resale Distribution)</option>
          <option value="SUPPLY_AND_SELL">Supply and Sell Directly (Dual Model)</option>
        </select>
      </section>

      {/* ── Header ── */}
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4 pb-4 border-b border-neutral-200">
        <div>
          <h1 className="text-xl font-semibold text-neutral-900 tracking-tight">Supplier Dashboard</h1>
          <p className="text-xs text-neutral-500 mt-0.5">Overview of supply operations, resale partnerships, and inventory buffers.</p>
        </div>

        <div className="flex items-center gap-2">
          <Link
            href="/supplier"
            className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium text-neutral-700 bg-white border border-neutral-300 rounded-md hover:bg-neutral-50 transition-colors"
          >
            <span>Manage Catalog</span>
            <ArrowUpRight size={14} className="text-neutral-400" />
          </Link>
          <Link
            href="/supplier/resale-requests"
            className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium text-white bg-neutral-900 rounded-md hover:bg-neutral-800 transition-colors"
          >
            <Inbox size={14} />
            <span>Review Requests</span>
            {resaleStats.pendingRequests > 0 && (
              <span className="ml-1 px-1.5 py-0.2 text-[10px] font-semibold bg-neutral-700 text-white rounded-full">
                {resaleStats.pendingRequests}
              </span>
            )}
          </Link>
        </div>
      </div>

      {/* ── Action Required Alert Banner ── */}
      {hasActionRequired && (
        <section className="rounded-lg border border-neutral-300 bg-neutral-50 p-4">
          <div className="flex items-center gap-2 mb-2">
            <span className="inline-block w-2 h-2 rounded-full bg-neutral-900"></span>
            <h2 className="text-xs font-semibold uppercase tracking-wider text-neutral-900">Tasks Requiring Attention</h2>
          </div>
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            {resaleStats.pendingRequests > 0 && (
              <div className="rounded-md border border-neutral-200 bg-white p-3 flex items-start justify-between">
                <div>
                  <div className="text-xs font-semibold text-neutral-900">
                    {resaleStats.pendingRequests} Resale Request{resaleStats.pendingRequests > 1 ? "s" : ""}
                  </div>
                  <div className="text-[11px] text-neutral-500 mt-0.5">Sellers requesting permission to distribute your SKUs.</div>
                </div>
                <Link
                  href="/supplier/resale-requests"
                  className="text-xs font-semibold text-neutral-900 hover:underline shrink-0 ml-2"
                >
                  Review &rarr;
                </Link>
              </div>
            )}
            {data && data.outOfStockCount > 0 && (
              <div className="rounded-md border border-neutral-200 bg-white p-3 flex items-start justify-between">
                <div>
                  <div className="text-xs font-semibold text-neutral-900">
                    {data.outOfStockCount} Out of Stock SKU{data.outOfStockCount > 1 ? "s" : ""}
                  </div>
                  <div className="text-[11px] text-neutral-500 mt-0.5">Depleted inventory blocking seller resale orders.</div>
                </div>
                <Link
                  href="/supplier/inventory"
                  className="text-xs font-semibold text-neutral-900 hover:underline shrink-0 ml-2"
                >
                  Restock &rarr;
                </Link>
              </div>
            )}
            {modStats.pendingApproval > 0 && (
              <div className="rounded-md border border-neutral-200 bg-white p-3 flex items-start justify-between">
                <div>
                  <div className="text-xs font-semibold text-neutral-900">
                    {modStats.pendingApproval} Pending Review
                  </div>
                  <div className="text-[11px] text-neutral-500 mt-0.5">Product submissions under administrative moderation.</div>
                </div>
                <Link
                  href="/supplier"
                  className="text-xs font-semibold text-neutral-900 hover:underline shrink-0 ml-2"
                >
                  View &rarr;
                </Link>
              </div>
            )}
          </div>
        </section>
      )}

      {/* ── Wholesale Operations Overview ── */}
      <section className="grid grid-cols-2 gap-3 lg:grid-cols-5">
        {[
          ["Catalog Products", productOps.products],
          ["Active Offers", productOps.active],
          ["Resale Enabled", productOps.resale],
          ["Allocated Units", productOps.allocated],
          ["Unallocated Units", productOps.unallocated],
        ].map(([label, value]) => (
          <div key={String(label)} className="rounded-lg border border-neutral-200 bg-white p-4">
            <div className="text-xs text-neutral-500 font-medium">{label}</div>
            <div className="mt-1 text-2xl font-semibold text-neutral-900 tracking-tight">{value}</div>
          </div>
        ))}
      </section>

      {/* ── 30-Day Metrics Grid ── */}
      {loading ? (
        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
          {[1, 2, 3, 4].map((i) => (
            <div key={i} className="h-24 bg-white border border-neutral-200 rounded-lg animate-pulse" />
          ))}
        </div>
      ) : data ? (
        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
          {/* Out of Stock */}
          <div className="bg-white border border-neutral-200 rounded-lg p-4">
            <div className="flex items-center justify-between text-neutral-500 mb-1">
              <span className="text-xs font-medium">Out of Stock SKUs</span>
              <AlertTriangle size={15} strokeWidth={1.75} className="text-neutral-400" />
            </div>
            <div className="text-2xl font-semibold text-neutral-900 tracking-tight">{data.outOfStockCount}</div>
            <div className="text-[11px] text-neutral-500 mt-1">
              {data.outOfStockCount > 0 ? "Immediate restock required" : "All products in stock"}
            </div>
          </div>

          {/* Low Stock Alerts */}
          <div className="bg-white border border-neutral-200 rounded-lg p-4">
            <div className="flex items-center justify-between text-neutral-500 mb-1">
              <span className="text-xs font-medium">Low Stock SKUs</span>
              <Layers size={15} strokeWidth={1.75} className="text-neutral-400" />
            </div>
            <div className="text-2xl font-semibold text-neutral-900 tracking-tight">{data.lowStockCount}</div>
            <div className="text-[11px] text-neutral-500 mt-1">Threshold: &le; 8 units remaining</div>
          </div>

          {/* Avg Stock / SKU */}
          <div className="bg-white border border-neutral-200 rounded-lg p-4">
            <div className="flex items-center justify-between text-neutral-500 mb-1">
              <span className="text-xs font-medium">Avg Units / SKU</span>
              <Package size={15} strokeWidth={1.75} className="text-neutral-400" />
            </div>
            <div className="text-2xl font-semibold text-neutral-900 tracking-tight">
              {data.avgStockPerProduct.toFixed(1)}
            </div>
            <div className="text-[11px] text-neutral-500 mt-1">Across {data.totalProducts} registered products</div>
          </div>

          {/* Wholesale Revenue */}
          <div className="bg-white border border-neutral-200 rounded-lg p-4">
            <div className="flex items-center justify-between text-neutral-500 mb-1">
              <span className="text-xs font-medium">Wholesale Revenue (30d)</span>
              <DollarSign size={15} strokeWidth={1.75} className="text-neutral-400" />
            </div>
            <div className="text-2xl font-semibold text-neutral-900 tracking-tight">
              ${data.totalRevenue.toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: 2 })}
            </div>
            <div className="text-[11px] text-neutral-500 mt-1">{data.totalOrders} total orders</div>
          </div>
        </div>
      ) : null}

      {/* ── Resale & Catalog Moderation Hub ── */}
      <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
        {/* Incoming Resale Requests */}
        <div className="bg-white border border-neutral-200 rounded-lg p-5">
          <div className="flex items-center justify-between mb-3 pb-2 border-b border-neutral-100">
            <div className="flex items-center gap-2">
              <Inbox size={16} className="text-neutral-700" />
              <h2 className="text-xs font-semibold text-neutral-900 uppercase tracking-wider">
                Seller Resale Proposals
              </h2>
            </div>
            <Link
              href="/supplier/resale-requests"
              className="text-xs text-neutral-900 hover:underline font-medium inline-flex items-center gap-0.5"
            >
              <span>Manage requests</span>
              <ChevronRight size={14} />
            </Link>
          </div>

          <div className="grid grid-cols-2 gap-3 pt-1">
            <Link
              href="/supplier/resale-requests"
              className="bg-neutral-50 rounded-md p-3 border border-neutral-200 hover:bg-neutral-100 transition-colors block"
            >
              <span className="text-[11px] font-medium text-neutral-500 block">Pending Inbound</span>
              <span className="text-lg font-semibold text-neutral-900 block mt-0.5">{resaleStats.pendingRequests}</span>
              <span className="text-[10px] text-neutral-600 block mt-0.5">Requires decision</span>
            </Link>

            <Link
              href="/supplier/partnerships"
              className="bg-neutral-50 rounded-md p-3 border border-neutral-200 hover:bg-neutral-100 transition-colors block"
            >
              <span className="text-[11px] font-medium text-neutral-500 block">Authorized Sellers</span>
              <span className="text-lg font-semibold text-neutral-900 block mt-0.5">{resaleStats.activePartnerships}</span>
              <span className="text-[10px] text-neutral-600 block mt-0.5">Active channels</span>
            </Link>
          </div>
        </div>

        {/* Catalog Moderation & Source Product Identity */}
        <div className="bg-white border border-neutral-200 rounded-lg p-5">
          <div className="flex items-center justify-between mb-3 pb-2 border-b border-neutral-100">
            <div className="flex items-center gap-2">
              <ShieldCheck size={16} className="text-neutral-700" />
              <h2 className="text-xs font-semibold text-neutral-900 uppercase tracking-wider">
                Catalog & Moderation
              </h2>
            </div>
            <Link
              href="/supplier"
              className="text-xs text-neutral-900 hover:underline font-medium inline-flex items-center gap-0.5"
            >
              <span>Catalog</span>
              <ChevronRight size={14} />
            </Link>
          </div>

          <div className="grid grid-cols-2 gap-3 pt-1">
            <div className="bg-neutral-50 rounded-md p-3 border border-neutral-200">
              <span className="text-[11px] font-medium text-neutral-500 block">Awaiting Moderation</span>
              <span className="text-lg font-semibold text-neutral-900 block mt-0.5">{modStats.pendingApproval}</span>
              <span className="text-[10px] text-neutral-600 block mt-0.5">Admin review</span>
            </div>

            <div className="bg-neutral-50 rounded-md p-3 border border-neutral-200">
              <span className="text-[11px] font-medium text-neutral-500 block">Source Products</span>
              <span className="text-lg font-semibold text-neutral-900 block mt-0.5">{data?.totalProducts ?? 0}</span>
              <span className="text-[10px] text-neutral-600 block mt-0.5">Wholesale items</span>
            </div>
          </div>
        </div>
      </div>

      {/* ── Restock Radar Table ── */}
      {data && (
        <div className="bg-white border border-neutral-200 rounded-lg p-5">
          <div className="flex items-center justify-between mb-4 pb-2 border-b border-neutral-100">
            <div>
              <h2 className="text-sm font-semibold text-neutral-900">Restock Radar</h2>
              <p className="text-xs text-neutral-500 mt-0.5">Products prioritized by depletion speed and days of stock cover.</p>
            </div>
            <Link
              href="/supplier/inventory"
              className="text-xs text-neutral-900 hover:underline font-medium inline-flex items-center gap-0.5"
            >
              <span>Manage inventory</span>
              <ChevronRight size={14} />
            </Link>
          </div>

          {data.restockSuggestions.length === 0 ? (
            <div className="text-center py-8 text-neutral-400 text-xs">
              No urgent restock items detected. All products have healthy inventory buffers.
            </div>
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-left text-xs border-collapse">
                <thead>
                  <tr className="border-b border-neutral-200 bg-neutral-50 text-neutral-600 uppercase tracking-wider text-[11px]">
                    <th className="py-2.5 px-3 font-medium">Product / SKU</th>
                    <th className="py-2.5 px-3 font-medium w-24 text-right">In Stock</th>
                    <th className="py-2.5 px-3 font-medium w-28 text-right">30d Sold</th>
                    <th className="py-2.5 px-3 font-medium w-28 text-right">Est. Cover</th>
                    <th className="py-2.5 px-3 font-medium w-24 text-center">Urgency</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-neutral-100">
                  {data.restockSuggestions.map((item) => (
                    <tr key={item.productId} className="hover:bg-neutral-50/70 transition-colors">
                      <td className="py-3 px-3">
                        <div className="font-medium text-neutral-900 truncate max-w-sm">{item.productName}</div>
                        <div className="text-[11px] text-neutral-400 font-mono mt-0.5">{item.productId}</div>
                      </td>
                      <td className="py-3 px-3 text-right font-medium text-neutral-800">{item.stockQuantity}</td>
                      <td className="py-3 px-3 text-right text-neutral-600">{item.soldLast30Days}</td>
                      <td className="py-3 px-3 text-right font-mono text-neutral-700">
                        {item.daysOfCover >= 999 ? "N/A" : `${item.daysOfCover}d`}
                      </td>
                      <td className="py-3 px-3 text-center">
                        <UrgencyBadge urgency={item.urgency} />
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      )}

      {/* ── Quick Action Navigation ── */}
      <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
        <Link
          href="/supplier"
          className="flex items-center gap-3 p-3 bg-white border border-neutral-200 rounded-lg hover:border-neutral-400 transition-colors group"
        >
          <div className="flex h-9 w-9 items-center justify-center rounded-md bg-neutral-100 text-neutral-700 group-hover:bg-neutral-900 group-hover:text-white transition-colors">
            <Package size={17} strokeWidth={1.75} />
          </div>
          <div>
            <div className="text-xs font-semibold text-neutral-900">Manage Catalog</div>
            <div className="text-[11px] text-neutral-500">Edit source products</div>
          </div>
        </Link>

        <Link
          href="/supplier/resale-requests"
          className="flex items-center gap-3 p-3 bg-white border border-neutral-200 rounded-lg hover:border-neutral-400 transition-colors group"
        >
          <div className="flex h-9 w-9 items-center justify-center rounded-md bg-neutral-100 text-neutral-700 group-hover:bg-neutral-900 group-hover:text-white transition-colors">
            <Inbox size={17} strokeWidth={1.75} />
          </div>
          <div>
            <div className="text-xs font-semibold text-neutral-900">Resale Requests</div>
            <div className="text-[11px] text-neutral-500">Review proposals</div>
          </div>
        </Link>

        <Link
          href="/supplier/bulk-upload"
          className="flex items-center gap-3 p-3 bg-white border border-neutral-200 rounded-lg hover:border-neutral-400 transition-colors group"
        >
          <div className="flex h-9 w-9 items-center justify-center rounded-md bg-neutral-100 text-neutral-700 group-hover:bg-neutral-900 group-hover:text-white transition-colors">
            <UploadCloud size={17} strokeWidth={1.75} />
          </div>
          <div>
            <div className="text-xs font-semibold text-neutral-900">CSV Bulk Upload</div>
            <div className="text-[11px] text-neutral-500">Batch import SKUs</div>
          </div>
        </Link>

        <Link
          href="/supplier/inventory"
          className="flex items-center gap-3 p-3 bg-white border border-neutral-200 rounded-lg hover:border-neutral-400 transition-colors group"
        >
          <div className="flex h-9 w-9 items-center justify-center rounded-md bg-neutral-100 text-neutral-700 group-hover:bg-neutral-900 group-hover:text-white transition-colors">
            <Layers size={17} strokeWidth={1.75} />
          </div>
          <div>
            <div className="text-xs font-semibold text-neutral-900">Stock Levels</div>
            <div className="text-[11px] text-neutral-500">Adjust wholesale units</div>
          </div>
        </Link>
      </div>

      {/* AI Agent Workspace */}
      <section className="mt-8">
        <AgentConsole
          role="SUPPLIER"
          presetGoals={[
            "Show my wholesale metrics overview and active catalog offers",
            "List incoming seller resale requests waiting for review",
            "View my wholesale earnings balance and recent transaction history",
            "Inspect catalog inventory levels and reserved stock allocations"
          ]}
        />
      </section>

      <RoleAssistantLauncher role="supplier" />
    </div>
  );
}
