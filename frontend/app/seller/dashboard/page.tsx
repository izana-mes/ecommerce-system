"use client";

import { useCallback, useEffect, useState } from "react";
import Link from "next/link";
import { getUser } from "@/lib/auth";
import toast from "react-hot-toast";
import {
  RotateCw,
  Plus,
  ArrowRight,
  AlertTriangle,
  Package,
  Layers,
  Search,
  CheckCircle2,
  Clock,
  Handshake,
  DollarSign,
  ShoppingCart,
} from "lucide-react";
import AgentConsole from "@/components/ai/AgentConsole";

type RevenuePoint = { day: string; orders: number; revenue: number };
type TopProduct = { productId: string; productName: string; soldQty: number; revenue: number };

type DashboardData = {
  totalRevenue: number;
  totalOrders: number;
  cancelledOrders: number;
  cancelRate: number;
  totalProducts: number;
  lowStockCount: number;
  availableBalance: number;
  pendingBalance: number;
  revenueByDay: RevenuePoint[];
  topSellingProducts: TopProduct[];
};

type ModerationSummary = {
  pending: number;
  changesRequested: number;
  rejected: number;
};

type ResaleSummary = {
  pendingRequests: number;
  activePartnerships: number;
};

type RecentSellerOrder = {
  orderNumber: string;
  productName: string;
  quantity: number;
  lineTotal: number;
  orderStatus: string;
  paymentStatus: string;
  customerName?: string;
  createdAt: string;
};

export default function SellerDashboardPage() {
  const token = getUser();
  const [data, setData] = useState<DashboardData | null>(null);
  const [moderation, setModeration] = useState<ModerationSummary>({ pending: 0, changesRequested: 0, rejected: 0 });
  const [resale, setResale] = useState<ResaleSummary>({ pendingRequests: 0, activePartnerships: 0 });
  const [recentOrders, setRecentOrders] = useState<RecentSellerOrder[]>([]);
  const [loading, setLoading] = useState(true);
  const [days, setDays] = useState(30);

  const fetchDashboard = useCallback(async (daysParam = 30) => {
    if (!token) return;
    try {
      const res = await fetch(`/api/v1/seller/dashboard?days=${daysParam}&lowStockThreshold=5`);
      const resData = await res.json();
      if (!res.ok) throw new Error(resData?.message || "Failed to load dashboard data");
      setData(resData.data);
    } catch (err: unknown) {
      toast.error(err instanceof Error ? err.message : "Failed to load dashboard");
    }
  }, [token]);

  const fetchAuxiliary = useCallback(async () => {
    if (!token) return;
    try {
      const [modRes, resaleRes, authRes, ordersRes] = await Promise.all([
        fetch("/api/products/change-requests/mine"),
        fetch("/api/v1/seller/resale/requests"),
        fetch("/api/v1/seller/resale/authorizations"),
        fetch("/api/v1/seller/orders?limit=5"),
      ]);

      if (modRes.ok) {
        const modData = await modRes.json();
        const items = Array.isArray(modData) ? modData : modData?.data || [];
        setModeration({
          pending: items.filter((x: { status?: string }) => x.status === "PENDING").length,
          changesRequested: items.filter((x: { status?: string }) => x.status === "CHANGES_REQUESTED").length,
          rejected: items.filter((x: { status?: string }) => x.status === "REJECTED").length,
        });
      }

      if (resaleRes.ok) {
        const resaleData = await resaleRes.json();
        const rItems = Array.isArray(resaleData?.content)
          ? resaleData.content
          : Array.isArray(resaleData?.data)
          ? resaleData.data
          : Array.isArray(resaleData)
          ? resaleData
          : [];
        setResale((prev) => ({
          ...prev,
          pendingRequests: rItems.filter((x: { status?: string }) => x.status === "PENDING").length,
        }));
      }

      if (authRes.ok) {
        const authData = await authRes.json();
        const aItems = Array.isArray(authData?.content)
          ? authData.content
          : Array.isArray(authData?.data)
          ? authData.data
          : Array.isArray(authData)
          ? authData
          : [];
        setResale((prev) => ({
          ...prev,
          activePartnerships: aItems.filter((x: { active?: boolean }) => x.active !== false).length,
        }));
      }

      if (ordersRes.ok) {
        const ordersData = await ordersRes.json();
        if (Array.isArray(ordersData?.data)) {
          setRecentOrders(ordersData.data.slice(0, 5));
        }
      }
    } catch {
      // Non-blocking
    }
  }, [token]);

  const loadAll = useCallback(async () => {
    setLoading(true);
    await Promise.all([fetchDashboard(days), fetchAuxiliary()]);
    setLoading(false);
  }, [days, fetchDashboard, fetchAuxiliary]);

  useEffect(() => {
    void loadAll();
  }, [loadAll]);

  const statusBadge = (s: string) => {
    const upper = (s || "").toUpperCase();
    if (["COMPLETED", "DELIVERED", "PAID"].includes(upper)) {
      return { bg: "#f0fdf4", text: "#166534", border: "#bbf7d0" };
    }
    if (["CANCELLED", "FAILED", "REJECTED"].includes(upper)) {
      return { bg: "#fef2f2", text: "#991b1b", border: "#fecaca" };
    }
    if (["PROCESSING", "PENDING", "CHANGES_REQUESTED"].includes(upper)) {
      return { bg: "#fefce8", text: "#854d0e", border: "#fef08a" };
    }
    return { bg: "#f5f5f4", text: "#525252", border: "#e5e5e5" };
  };

  return (
    <div style={{ maxWidth: 1200, margin: "0 auto", padding: "24px 20px" }}>
      {/* Top Header */}
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "flex-start", marginBottom: 20, flexWrap: "wrap", gap: 12 }}>
        <div>
          <h1 style={{ fontSize: 20, fontWeight: 700, color: "#171717", margin: 0 }}>Seller Workspace</h1>
          <p style={{ fontSize: 13, color: "#737373", margin: "3px 0 0 0" }}>Manage your store catalog, customer orders, and supplier partnerships</p>
        </div>
        <div style={{ display: "flex", gap: 8, alignItems: "center" }}>
          <select
            value={days}
            onChange={(e) => setDays(Number(e.target.value))}
            style={{ fontSize: 12, padding: "6px 10px", borderRadius: 4, border: "1px solid #e5e5e5", background: "#ffffff", color: "#171717" }}
          >
            <option value={7}>Last 7 days</option>
            <option value={30}>Last 30 days</option>
            <option value={90}>Last 90 days</option>
          </select>
          <button
            type="button"
            onClick={() => void loadAll()}
            style={{ display: "flex", alignItems: "center", gap: 5, padding: "6px 12px", fontSize: 12, fontWeight: 600, borderRadius: 4, border: "1px solid #e5e5e5", background: "#ffffff", color: "#171717", cursor: "pointer" }}
          >
            <RotateCw size={13} /> Refresh
          </button>
          <Link
            href="/seller?action=new"
            style={{ display: "flex", alignItems: "center", gap: 5, padding: "6px 12px", fontSize: 12, fontWeight: 600, borderRadius: 4, border: "1px solid #171717", background: "#171717", color: "#ffffff", textDecoration: "none" }}
          >
            <Plus size={13} /> Add Product
          </Link>
        </div>
      </div>

      {/* Action Required Banner (Priority Tasks) */}
      {(moderation.changesRequested > 0 || (data?.lowStockCount ?? 0) > 0 || resale.pendingRequests > 0) && (
        <div style={{ marginBottom: 20, border: "1px solid #fecaca", background: "#fff5f5", borderRadius: 4, padding: "14px 18px" }}>
          <div style={{ fontSize: 13, fontWeight: 700, color: "#991b1b", marginBottom: 6, display: "flex", alignItems: "center", gap: 6 }}>
            <AlertTriangle size={15} /> Action Items Requiring Attention
          </div>
          <div style={{ display: "flex", flexWrap: "wrap", gap: 16, fontSize: 13 }}>
            {moderation.changesRequested > 0 && (
              <Link
                href="/seller?tab=requests"
                style={{ color: "#991b1b", textDecoration: "underline", fontWeight: 600 }}
              >
                {moderation.changesRequested} product(s) require revisions from Admin &rarr;
              </Link>
            )}
            {(data?.lowStockCount ?? 0) > 0 && (
              <Link
                href="/seller/inventory"
                style={{ color: "#991b1b", textDecoration: "underline", fontWeight: 600 }}
              >
                {data?.lowStockCount} product(s) low or out of stock &rarr;
              </Link>
            )}
            {resale.pendingRequests > 0 && (
              <Link
                href="/seller/resale-requests"
                style={{ color: "#854d0e", textDecoration: "underline", fontWeight: 600 }}
              >
                {resale.pendingRequests} resale request(s) awaiting supplier review &rarr;
              </Link>
            )}
          </div>
        </div>
      )}

      {/* 30-Day Metrics Grid */}
      <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(220px, 1fr))", border: "1px solid #e5e5e5", borderRadius: 4, background: "#ffffff", marginBottom: 24 }}>
        <div style={{ padding: "16px 20px", borderRight: "1px solid #e5e5e5" }}>
          <div style={{ fontSize: 11, fontWeight: 700, textTransform: "uppercase", color: "#737373" }}>Gross Revenue</div>
          <div style={{ fontSize: 24, fontWeight: 700, color: "#171717", marginTop: 4 }}>
            ${(data?.totalRevenue ?? 0).toFixed(2)}
          </div>
          <div style={{ fontSize: 11, color: "#737373", marginTop: 2 }}>Available: ${(data?.availableBalance ?? 0).toFixed(2)}</div>
        </div>

        <div style={{ padding: "16px 20px", borderRight: "1px solid #e5e5e5" }}>
          <div style={{ fontSize: 11, fontWeight: 700, textTransform: "uppercase", color: "#737373" }}>Total Orders</div>
          <div style={{ fontSize: 24, fontWeight: 700, color: "#171717", marginTop: 4 }}>
            {data?.totalOrders ?? 0}
          </div>
          <div style={{ fontSize: 11, color: (data?.cancelledOrders ?? 0) > 0 ? "#991b1b" : "#737373", marginTop: 2 }}>
            {data?.cancelledOrders ?? 0} cancelled ({data?.cancelRate ?? 0}%)
          </div>
        </div>

        <div style={{ padding: "16px 20px", borderRight: "1px solid #e5e5e5" }}>
          <div style={{ fontSize: 11, fontWeight: 700, textTransform: "uppercase", color: "#737373" }}>Active Products</div>
          <div style={{ fontSize: 24, fontWeight: 700, color: "#171717", marginTop: 4 }}>
            {data?.totalProducts ?? 0}
          </div>
          <div style={{ fontSize: 11, color: "#737373", marginTop: 2 }}>
            {moderation.pending} in admin review
          </div>
        </div>

        <div style={{ padding: "16px 20px" }}>
          <div style={{ fontSize: 11, fontWeight: 700, textTransform: "uppercase", color: "#737373" }}>Supplier Partnerships</div>
          <div style={{ fontSize: 24, fontWeight: 700, color: "#171717", marginTop: 4 }}>
            {resale.activePartnerships}
          </div>
          <div style={{ fontSize: 11, color: "#737373", marginTop: 2 }}>
            <Link href="/seller/supplier-catalog" style={{ color: "#171717", textDecoration: "underline" }}>
              Find more products &rarr;
            </Link>
          </div>
        </div>
      </div>

      {/* Main Tables Grid: Recent Orders & Top Products */}
      <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(460px, 1fr))", gap: 20, marginBottom: 24 }}>
        {/* Recent Orders */}
        <div style={{ border: "1px solid #e5e5e5", borderRadius: 4, background: "#ffffff" }}>
          <div style={{ padding: "14px 18px", borderBottom: "1px solid #e5e5e5", display: "flex", justifyContent: "space-between", alignItems: "center" }}>
            <div style={{ fontSize: 13, fontWeight: 700, color: "#171717", textTransform: "uppercase", letterSpacing: "0.04em" }}>
              Recent Orders
            </div>
            <Link href="/seller/orders" style={{ fontSize: 12, fontWeight: 600, color: "#171717", textDecoration: "none" }}>
              View all orders &rarr;
            </Link>
          </div>

          {recentOrders.length === 0 ? (
            <div style={{ padding: "28px", textAlign: "center", color: "#737373", fontSize: 13 }}>No recent orders.</div>
          ) : (
            <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 13, textAlign: "left" }}>
              <thead>
                <tr style={{ background: "#fafafa", borderBottom: "1px solid #e5e5e5", fontSize: 11, textTransform: "uppercase", color: "#737373" }}>
                  <th style={{ padding: "8px 16px" }}>Order</th>
                  <th style={{ padding: "8px 16px" }}>Product</th>
                  <th style={{ padding: "8px 16px" }}>Total</th>
                  <th style={{ padding: "8px 16px", textAlign: "right" }}>Status</th>
                </tr>
              </thead>
              <tbody>
                {recentOrders.map((o, idx) => {
                  const b = statusBadge(o.orderStatus);
                  return (
                    <tr key={idx} style={{ borderBottom: idx < recentOrders.length - 1 ? "1px solid #e5e5e5" : "none" }}>
                      <td style={{ padding: "10px 16px", fontWeight: 700, color: "#171717" }}>
                        #{o.orderNumber}
                        <div style={{ fontSize: 11, color: "#737373", fontWeight: 400 }}>{o.customerName || "Customer"}</div>
                      </td>
                      <td style={{ padding: "10px 16px", color: "#171717" }}>
                        {o.productName}
                        <span style={{ fontSize: 11, color: "#737373", marginLeft: 4 }}>x{o.quantity}</span>
                      </td>
                      <td style={{ padding: "10px 16px", fontWeight: 600, color: "#171717" }}>
                        ${(o.lineTotal ?? 0).toFixed(2)}
                      </td>
                      <td style={{ padding: "10px 16px", textAlign: "right" }}>
                        <span style={{ padding: "2px 6px", borderRadius: 3, fontSize: 10, fontWeight: 700, background: b.bg, color: b.text, border: `1px solid ${b.border}` }}>
                          {o.orderStatus?.toUpperCase()}
                        </span>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          )}
        </div>

        {/* Top Selling Products */}
        <div style={{ border: "1px solid #e5e5e5", borderRadius: 4, background: "#ffffff" }}>
          <div style={{ padding: "14px 18px", borderBottom: "1px solid #e5e5e5", display: "flex", justifyContent: "space-between", alignItems: "center" }}>
            <div style={{ fontSize: 13, fontWeight: 700, color: "#171717", textTransform: "uppercase", letterSpacing: "0.04em" }}>
              Top Products by Sales
            </div>
            <Link href="/seller" style={{ fontSize: 12, fontWeight: 600, color: "#171717", textDecoration: "none" }}>
              Manage catalog &rarr;
            </Link>
          </div>

          {(!data?.topSellingProducts || data.topSellingProducts.length === 0) ? (
            <div style={{ padding: "28px", textAlign: "center", color: "#737373", fontSize: 13 }}>No product sales recorded yet.</div>
          ) : (
            <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 13, textAlign: "left" }}>
              <thead>
                <tr style={{ background: "#fafafa", borderBottom: "1px solid #e5e5e5", fontSize: 11, textTransform: "uppercase", color: "#737373" }}>
                  <th style={{ padding: "8px 16px" }}>Product</th>
                  <th style={{ padding: "8px 16px", textAlign: "center" }}>Units Sold</th>
                  <th style={{ padding: "8px 16px", textAlign: "right" }}>Total Revenue</th>
                </tr>
              </thead>
              <tbody>
                {data.topSellingProducts.map((p, idx) => (
                  <tr key={idx} style={{ borderBottom: idx < data.topSellingProducts.length - 1 ? "1px solid #e5e5e5" : "none" }}>
                    <td style={{ padding: "10px 16px" }}>
                      <div style={{ fontWeight: 600, color: "#171717" }}>{p.productName}</div>
                      <div style={{ fontSize: 11, color: "#737373" }}>ID: {p.productId}</div>
                    </td>
                    <td style={{ padding: "10px 16px", textAlign: "center", fontWeight: 700, color: "#171717" }}>
                      {p.soldQty}
                    </td>
                    <td style={{ padding: "10px 16px", textAlign: "right", fontWeight: 700, color: "#171717" }}>
                      ${(p.revenue ?? 0).toFixed(2)}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </div>

        {/* AI Agent Workspace */}
        <div style={{ marginTop: "32px" }}>
          <AgentConsole
            role="SELLER"
            context={{ currentPage: "/seller/dashboard", entityType: "seller-dashboard" }}
            presetGoals={[
              "Show my store performance overview and pending orders",
              "Check low stock resale items and find supplier restocking offers",
              "Review my financial balance and recent transaction history",
              "Draft an optimized product description for a fashion collection"
            ]}
          />
        </div>
      </div>
    </div>
  );
}
