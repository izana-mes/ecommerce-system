"use client";

import { useCallback, useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import Link from "next/link";
import AgentConsole from "@/components/ai/AgentConsole";
import {
  Truck,
  RotateCw,
  Search,
  CheckCircle2,
  Clock,
  AlertTriangle,
  ArrowRight,
  PackageCheck,
  MapPin,
  Check,
} from "lucide-react";
import { getUser } from "@/lib/auth";
import { useShipperSocket } from "@/hooks/useShipperSocket";
import toast from "react-hot-toast";

interface PerformanceStats {
  completedDeliveries: number;
  failedDeliveries: number;
  successRatePercent: number;
  averageDeliveryMinutes: number;
  lateDeliveries: number;
}

interface AssignedOrderItem {
  orderId: number;
  orderNumber: string;
  orderStatus: string;
  shipperUserId: string | null;
  customerName?: string;
  customerPhone?: string;
  shippingAddress?: string;
  expectedDeliveryAt: string | null;
  pickedUpAt: string | null;
  deliveredAt: string | null;
  failedAt: string | null;
}

export default function ShipperDashboardPage() {
  const router = useRouter();
  const user = getUser();
  const shipperUserId = user?.id as string | undefined;

  const [stats, setStats] = useState<PerformanceStats | null>(null);
  const [activeOrders, setActiveOrders] = useState<AssignedOrderItem[]>([]);
  const [availableOrders, setAvailableOrders] = useState<AssignedOrderItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [searchQuery, setSearchQuery] = useState("");
  const [searching, setSearching] = useState(false);
  const [claimingId, setClaimingId] = useState<number | null>(null);

  const fetchStats = useCallback(async () => {
    if (!user || !shipperUserId) return;
    try {
      const from = new Date();
      from.setDate(from.getDate() - 30);
      const params = new URLSearchParams({
        from: from.toISOString().slice(0, 19),
        to: new Date().toISOString().slice(0, 19),
      });
      const res = await fetch(
        `/api/v1/shipper/shippers/${shipperUserId}/performance?${params.toString()}`
      );
      const data = await res.json();
      if (res.ok && data?.data) setStats(data.data);
    } catch {
      // silent
    }
  }, [shipperUserId, user]);

  const fetchOrders = useCallback(async () => {
    if (!user) return;
    try {
      const [assignedRes, availRes] = await Promise.all([
        fetch(`/api/v1/shipper/orders?activeOnly=true&limit=10`),
        fetch(`/api/v1/shipper/orders/available?limit=5`),
      ]);
      const assignedData = await assignedRes.json();
      const availData = await availRes.json();

      if (assignedRes.ok && Array.isArray(assignedData?.data)) {
        setActiveOrders(assignedData.data);
      }
      if (availRes.ok && Array.isArray(availData?.data)) {
        setAvailableOrders(availData.data);
      }
    } catch {
      // silent
    }
  }, [user]);

  const loadAll = useCallback(async () => {
    if (!user) {
      router.replace("/login?returnTo=/shipper/dashboard");
      return;
    }
    setLoading(true);
    await Promise.all([fetchStats(), fetchOrders()]);
    setLoading(false);
  }, [user, router, fetchStats, fetchOrders]);

  useEffect(() => {
    void loadAll();
  }, [loadAll]);

  // Real-time updates via WebSocket
  const { connected } = useShipperSocket(shipperUserId, () => {
    void fetchStats();
    void fetchOrders();
  });

  const handleClaim = async (orderId: number) => {
    setClaimingId(orderId);
    try {
      const res = await fetch(`/api/v1/shipper/orders/${orderId}/claim`, { method: "POST" });
      const data = await res.json();
      if (!res.ok) throw new Error(data?.message || "Failed to claim order");
      toast.success("Order claimed! Added to your active deliveries.");
      await fetchOrders();
    } catch (e) {
      toast.error(e instanceof Error ? e.message : "Failed to claim");
    } finally {
      setClaimingId(null);
    }
  };

  const handleSearchSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!searchQuery.trim()) return;
    router.push(`/shipper/orders?q=${encodeURIComponent(searchQuery.trim())}`);
  };

  const fmtTime = (iso: string | null) => {
    if (!iso) return "—";
    return new Date(iso).toLocaleString("en-US", {
      month: "short",
      day: "numeric",
      hour: "2-digit",
      minute: "2-digit",
    });
  };

  return (
    <>
      {/* Top Header */}
      <div className="sh-topbar">
        <div className="sh-topbar-title">
          <h1>Shipper Operations</h1>
        </div>
        <div className="sh-topbar-actions">
          <div style={{ display: "flex", alignItems: "center", gap: 6, marginRight: 8 }}>
            <span
              style={{
                width: 8,
                height: 8,
                borderRadius: "50%",
                background: connected ? "#16a34a" : "#dc2626",
                display: "inline-block",
              }}
            />
            <span style={{ fontSize: 12, color: connected ? "#16a34a" : "#dc2626", fontWeight: 600 }}>
              {connected ? "Connected" : "Offline"}
            </span>
          </div>
          <button className="sh-btn sh-btn-secondary sh-btn-sm" onClick={() => void loadAll()} title="Refresh data">
            <RotateCw size={14} strokeWidth={1.75} />
            <span>Refresh</span>
          </button>
        </div>
      </div>

      <div className="sh-content">
        <div className="sh-section-gap">
          {/* Quick Lookup Bar */}
          <div className="sh-card" style={{ padding: "14px 18px" }}>
            <form onSubmit={handleSearchSubmit} style={{ display: "flex", gap: 10, alignItems: "center" }}>
              <Search size={16} strokeWidth={2} style={{ color: "#737373", flexShrink: 0 }} />
              <input
                type="text"
                className="sh-input"
                placeholder="Find delivery by Order # or Order ID (e.g. ORD-101 or 42)..."
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
                style={{ flex: 1, border: "none", background: "transparent", padding: 0, boxShadow: "none" }}
              />
              <button type="submit" className="sh-btn sh-btn-primary sh-btn-sm" disabled={!searchQuery.trim()}>
                Find Order
              </button>
            </form>
          </div>

          {/* 30-Day Operational Metrics (Minimalist Table/Grid) */}
          <div className="sh-card" style={{ padding: 0 }}>
            <div style={{ padding: "12px 18px", borderBottom: "1px solid var(--sh-border)", display: "flex", justifyContent: "space-between", alignItems: "center" }}>
              <span style={{ fontSize: 13, fontWeight: 700, textTransform: "uppercase", letterSpacing: "0.05em", color: "#525252" }}>
                30-Day Performance Summary
              </span>
              <span style={{ fontSize: 12, color: "#737373" }}>Rolling 30 days</span>
            </div>
            <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(180px, 1fr))", borderBottom: "1px solid var(--sh-border)" }}>
              <div style={{ padding: "14px 18px", borderRight: "1px solid var(--sh-border)" }}>
                <div style={{ fontSize: 11, color: "#737373", textTransform: "uppercase", fontWeight: 600 }}>Completed Deliveries</div>
                <div style={{ fontSize: 24, fontWeight: 700, color: "#171717", marginTop: 4 }}>
                  {stats?.completedDeliveries ?? 0}
                </div>
              </div>
              <div style={{ padding: "14px 18px", borderRight: "1px solid var(--sh-border)" }}>
                <div style={{ fontSize: 11, color: "#737373", textTransform: "uppercase", fontWeight: 600 }}>Success Rate</div>
                <div style={{ fontSize: 24, fontWeight: 700, color: "#16a34a", marginTop: 4 }}>
                  {stats?.successRatePercent != null ? `${stats.successRatePercent}%` : "—"}
                </div>
              </div>
              <div style={{ padding: "14px 18px", borderRight: "1px solid var(--sh-border)" }}>
                <div style={{ fontSize: 11, color: "#737373", textTransform: "uppercase", fontWeight: 600 }}>Avg Delivery Time</div>
                <div style={{ fontSize: 24, fontWeight: 700, color: "#171717", marginTop: 4 }}>
                  {stats?.averageDeliveryMinutes ? `${Math.round(stats.averageDeliveryMinutes)} min` : "—"}
                </div>
              </div>
              <div style={{ padding: "14px 18px" }}>
                <div style={{ fontSize: 11, color: "#737373", textTransform: "uppercase", fontWeight: 600 }}>Failed / Late</div>
                <div style={{ fontSize: 24, fontWeight: 700, color: (stats?.failedDeliveries ?? 0) > 0 ? "#dc2626" : "#171717", marginTop: 4 }}>
                  {stats?.failedDeliveries ?? 0} <span style={{ fontSize: 13, fontWeight: 400, color: "#737373" }}>({stats?.lateDeliveries ?? 0} late)</span>
                </div>
              </div>
            </div>
          </div>

          {/* Active Deliveries Section */}
          <div className="sh-card" style={{ padding: 0 }}>
            <div style={{ padding: "14px 18px", borderBottom: "1px solid var(--sh-border)", display: "flex", justifyContent: "space-between", alignItems: "center" }}>
              <div>
                <h2 style={{ fontSize: 14, fontWeight: 700, color: "#171717", margin: 0 }}>Active Deliveries Requiring Action</h2>
                <p style={{ fontSize: 12, color: "#737373", margin: "2px 0 0 0" }}>Shipments currently assigned to you for pickup or delivery</p>
              </div>
              <Link href="/shipper/orders" className="sh-btn sh-btn-secondary sh-btn-sm" style={{ gap: 4 }}>
                <span>View All Orders</span>
                <ArrowRight size={13} />
              </Link>
            </div>

            {loading ? (
              <div style={{ padding: "30px", textAlign: "center", color: "#737373", fontSize: 13 }}>Loading active shipments...</div>
            ) : activeOrders.length === 0 ? (
              <div style={{ padding: "36px 18px", textAlign: "center", color: "#737373" }}>
                <PackageCheck size={32} strokeWidth={1.5} style={{ margin: "0 auto 8px auto", color: "#a3a3a3" }} />
                <div style={{ fontWeight: 600, fontSize: 14, color: "#171717" }}>No active deliveries assigned</div>
                <p style={{ fontSize: 12, marginTop: 4 }}>You have no pending deliveries in progress. Check available orders below to claim new deliveries.</p>
              </div>
            ) : (
              <div style={{ overflowX: "auto" }}>
                <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 13, textAlign: "left" }}>
                  <thead>
                    <tr style={{ borderBottom: "1px solid var(--sh-border)", background: "#fbfbfb", color: "#737373", fontSize: 11, textTransform: "uppercase" }}>
                      <th style={{ padding: "10px 18px" }}>Order</th>
                      <th style={{ padding: "10px 18px" }}>Customer & Destination</th>
                      <th style={{ padding: "10px 18px" }}>Expected Delivery</th>
                      <th style={{ padding: "10px 18px" }}>Status</th>
                      <th style={{ padding: "10px 18px", textAlign: "right" }}>Action</th>
                    </tr>
                  </thead>
                  <tbody>
                    {activeOrders.map((o) => (
                      <tr key={o.orderId} style={{ borderBottom: "1px solid var(--sh-border)" }}>
                        <td style={{ padding: "12px 18px", verticalAlign: "top" }}>
                          <span style={{ fontWeight: 700, color: "#171717" }}>{o.orderNumber}</span>
                          <div style={{ fontSize: 11, color: "#737373" }}>#{o.orderId}</div>
                        </td>
                        <td style={{ padding: "12px 18px", verticalAlign: "top" }}>
                          <div style={{ fontWeight: 600, color: "#171717" }}>{o.customerName || "Customer"}</div>
                          {o.customerPhone && (
                            <div style={{ fontSize: 12, color: "#737373" }}>Tel: {o.customerPhone}</div>
                          )}
                          <div style={{ fontSize: 12, color: "#525252", marginTop: 2 }}>{o.shippingAddress || "Address on file"}</div>
                        </td>
                        <td style={{ padding: "12px 18px", verticalAlign: "top" }}>
                          <div style={{ fontSize: 12, color: "#171717" }}>{fmtTime(o.expectedDeliveryAt)}</div>
                          {o.pickedUpAt && (
                            <div style={{ fontSize: 11, color: "#16a34a" }}>Picked up: {fmtTime(o.pickedUpAt)}</div>
                          )}
                        </td>
                        <td style={{ padding: "12px 18px", verticalAlign: "top" }}>
                          <span
                            style={{
                              display: "inline-block",
                              padding: "2px 8px",
                              borderRadius: 4,
                              fontSize: 11,
                              fontWeight: 600,
                              textTransform: "uppercase",
                              background: o.orderStatus === "processing" ? "#fef3c7" : "#f5f5f4",
                              color: o.orderStatus === "processing" ? "#92400e" : "#525252",
                            }}
                          >
                            {o.orderStatus}
                          </span>
                        </td>
                        <td style={{ padding: "12px 18px", textAlign: "right", verticalAlign: "top" }}>
                          <Link
                            href={`/shipper/orders?q=${encodeURIComponent(o.orderNumber)}`}
                            className="sh-btn sh-btn-secondary sh-btn-sm"
                            style={{ fontWeight: 600 }}
                          >
                            Manage Delivery
                          </Link>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>

          {/* Available Deliveries Ready for Pickup */}
          <div className="sh-card" style={{ padding: 0 }}>
            <div style={{ padding: "14px 18px", borderBottom: "1px solid var(--sh-border)", display: "flex", justifyContent: "space-between", alignItems: "center" }}>
              <div>
                <h2 style={{ fontSize: 14, fontWeight: 700, color: "#171717", margin: 0 }}>Available Orders Ready for Delivery</h2>
                <p style={{ fontSize: 12, color: "#737373", margin: "2px 0 0 0" }}>Orders waiting for fulfillment that you can claim and deliver</p>
              </div>
            </div>

            {loading ? (
              <div style={{ padding: "30px", textAlign: "center", color: "#737373", fontSize: 13 }}>Checking available orders...</div>
            ) : availableOrders.length === 0 ? (
              <div style={{ padding: "28px 18px", textAlign: "center", color: "#737373", fontSize: 13 }}>
                No unassigned orders ready for pickup at this moment.
              </div>
            ) : (
              <div style={{ overflowX: "auto" }}>
                <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 13, textAlign: "left" }}>
                  <thead>
                    <tr style={{ borderBottom: "1px solid var(--sh-border)", background: "#fbfbfb", color: "#737373", fontSize: 11, textTransform: "uppercase" }}>
                      <th style={{ padding: "10px 18px" }}>Order</th>
                      <th style={{ padding: "10px 18px" }}>Customer & Destination</th>
                      <th style={{ padding: "10px 18px" }}>Status</th>
                      <th style={{ padding: "10px 18px", textAlign: "right" }}>Claim</th>
                    </tr>
                  </thead>
                  <tbody>
                    {availableOrders.map((o) => (
                      <tr key={o.orderId} style={{ borderBottom: "1px solid var(--sh-border)" }}>
                        <td style={{ padding: "12px 18px", verticalAlign: "top" }}>
                          <span style={{ fontWeight: 700, color: "#171717" }}>{o.orderNumber}</span>
                          <div style={{ fontSize: 11, color: "#737373" }}>#{o.orderId}</div>
                        </td>
                        <td style={{ padding: "12px 18px", verticalAlign: "top" }}>
                          <div style={{ fontWeight: 600, color: "#171717" }}>{o.customerName || "Customer"}</div>
                          <div style={{ fontSize: 12, color: "#525252" }}>{o.shippingAddress || "Delivery address on file"}</div>
                        </td>
                        <td style={{ padding: "12px 18px", verticalAlign: "top" }}>
                          <span style={{ display: "inline-block", padding: "2px 8px", borderRadius: 4, fontSize: 11, fontWeight: 600, background: "#f5f5f4", color: "#525252", textTransform: "uppercase" }}>
                            {o.orderStatus}
                          </span>
                        </td>
                        <td style={{ padding: "12px 18px", textAlign: "right", verticalAlign: "top" }}>
                          <button
                            type="button"
                            className="sh-btn sh-btn-primary sh-btn-sm"
                            disabled={claimingId === o.orderId}
                            onClick={() => void handleClaim(o.orderId)}
                            style={{ fontWeight: 600 }}
                          >
                            <Check size={13} style={{ marginRight: 4 }} />
                            {claimingId === o.orderId ? "Claiming..." : "Claim Delivery"}
                          </button>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>

          {/* AI Agent Operations Workspace */}
          <div style={{ marginTop: "32px" }}>
            <AgentConsole
              role="SHIPPER"
              presetGoals={[
                "Show my assigned delivery orders for today",
                "Check available unassigned deliveries ready for pickup",
                "View my on-time delivery performance metrics",
                "Report a delivery issue with a customer order"
              ]}
            />
          </div>
        </div>
      </div>
    </>
  );
}
