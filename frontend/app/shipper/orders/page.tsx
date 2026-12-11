"use client";

import { useCallback, useEffect, useState, useTransition } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import {
  RotateCw,
  Search,
  CheckCircle2,
  XCircle,
  Truck,
  Phone,
  MapPin,
  Clock,
  Package,
  AlertTriangle,
  Check,
  ChevronRight,
  X,
} from "lucide-react";
import { getUser } from "@/lib/auth";
import toast from "react-hot-toast";
import { useShipperSocket } from "@/hooks/useShipperSocket";

interface OrderItemDetail {
  productId: string;
  productName: string;
  quantity: number;
  size?: string;
  unitPrice?: number;
  lineTotal?: number;
}

interface OrderDetail {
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
  failureReason: string | null;
  items?: OrderItemDetail[];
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

export default function ShipperOrdersPage() {
  const router = useRouter();
  const searchParams = useSearchParams();
  const user = getUser();
  const shipperUserId = user?.id as string | undefined;

  const [activeTab, setActiveTab] = useState<"active" | "available" | "history">("active");
  const [orders, setOrders] = useState<AssignedOrderItem[]>([]);
  const [loadingList, setLoadingList] = useState(false);

  // Search & Detail
  const [searchQuery, setSearchQuery] = useState(searchParams.get("q") || "");
  const [selectedOrder, setSelectedOrder] = useState<OrderDetail | null>(null);
  const [loadingDetail, setLoadingDetail] = useState(false);

  // Action states
  const [actionBusy, setActionBusy] = useState(false);
  const [showFailureModal, setShowFailureModal] = useState(false);
  const [failureReason, setFailureReason] = useState("");
  const [failureNote, setFailureNote] = useState("");
  const [expectedDeliveryAt, setExpectedDeliveryAt] = useState("");

  const fetchOrdersForTab = useCallback(async (tab: "active" | "available" | "history") => {
    if (!user) return;
    setLoadingList(true);
    try {
      let endpoint = `/api/v1/shipper/orders?activeOnly=true&limit=100`;
      if (tab === "available") {
        endpoint = `/api/v1/shipper/orders/available?limit=100`;
      } else if (tab === "history") {
        endpoint = `/api/v1/shipper/orders?activeOnly=false&limit=100`;
      }

      const res = await fetch(endpoint);
      const data = await res.json();
      if (!res.ok) throw new Error(data?.message || "Failed to load orders");
      const items: AssignedOrderItem[] = Array.isArray(data?.data) ? data.data : [];

      if (tab === "history") {
        // filter out in-progress ones from history
        setOrders(items.filter((o) => ["completed", "cancelled"].includes(o.orderStatus?.toLowerCase())));
      } else {
        setOrders(items);
      }
    } catch (e) {
      toast.error(e instanceof Error ? e.message : "Failed to load orders");
      setOrders([]);
    } finally {
      setLoadingList(false);
    }
  }, [user]);

  const loadOrderDetail = useCallback(async (query: string) => {
    if (!query.trim()) return;
    setLoadingDetail(true);
    try {
      const res = await fetch(`/api/v1/shipper/orders/lookup?query=${encodeURIComponent(query.trim())}`);
      const data = await res.json();
      if (!res.ok) throw new Error(data?.message || "Order not found");
      setSelectedOrder(data.data);
    } catch (e) {
      toast.error(e instanceof Error ? e.message : "Lookup failed");
      setSelectedOrder(null);
    } finally {
      setLoadingDetail(false);
    }
  }, []);

  useEffect(() => {
    void fetchOrdersForTab(activeTab);
  }, [activeTab, fetchOrdersForTab]);

  useEffect(() => {
    const q = searchParams.get("q");
    if (q) {
      setSearchQuery(q);
      void loadOrderDetail(q);
    }
  }, [searchParams, loadOrderDetail]);

  // Real-time socket
  const { connected } = useShipperSocket(shipperUserId, (event) => {
    void fetchOrdersForTab(activeTab);
    if (selectedOrder && (selectedOrder.orderId === event.orderId || selectedOrder.orderNumber === event.orderNumber)) {
      void loadOrderDetail(selectedOrder.orderNumber);
    }
  });

  const handleClaim = async (orderId: number) => {
    setActionBusy(true);
    try {
      const res = await fetch(`/api/v1/shipper/orders/${orderId}/claim`, { method: "POST" });
      const data = await res.json();
      if (!res.ok) throw new Error(data?.message || "Failed to claim order");
      toast.success("Order claimed! Added to active deliveries.");
      await fetchOrdersForTab(activeTab);
      if (selectedOrder?.orderId === orderId) {
        setSelectedOrder(data.data);
      }
    } catch (e) {
      toast.error(e instanceof Error ? e.message : "Claim failed");
    } finally {
      setActionBusy(false);
    }
  };

  const handleStatusUpdate = async (status: "PICKED_UP" | "DELIVERED" | "FAILED", reason?: string, note?: string) => {
    if (!selectedOrder) return;
    setActionBusy(true);
    try {
      const payload: Record<string, unknown> = {
        status,
        note: note || undefined,
        failureReason: reason || undefined,
        expectedDeliveryAt: status === "PICKED_UP" && expectedDeliveryAt ? expectedDeliveryAt : undefined,
      };

      const res = await fetch(`/api/v1/shipper/orders/${selectedOrder.orderId}/status`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(payload),
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data?.message || "Status update failed");

      toast.success(`Delivery status updated: ${status}`);
      setShowFailureModal(false);
      setFailureReason("");
      setFailureNote("");

      await fetchOrdersForTab(activeTab);
      await loadOrderDetail(selectedOrder.orderNumber);
    } catch (e) {
      toast.error(e instanceof Error ? e.message : "Update failed");
    } finally {
      setActionBusy(false);
    }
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

  const statusBadge = (s: string) => {
    const lower = (s || "").toLowerCase();
    if (lower === "completed" || lower === "delivered") {
      return { bg: "#f0fdf4", text: "#166534", border: "#bbf7d0", label: "DELIVERED" };
    }
    if (lower === "cancelled" || lower === "failed") {
      return { bg: "#fef2f2", text: "#991b1b", border: "#fecaca", label: "FAILED / CANCELLED" };
    }
    if (lower === "processing") {
      return { bg: "#fefce8", text: "#854d0e", border: "#fef08a", label: "IN TRANSIT" };
    }
    return { bg: "#f5f5f4", text: "#525252", border: "#e5e5e5", label: s.toUpperCase() };
  };

  return (
    <>
      {/* Top Header */}
      <div className="sh-topbar">
        <div className="sh-topbar-title">
          <h1>Delivery Management</h1>
        </div>
        <div className="sh-topbar-actions">
          <button
            className="sh-btn sh-btn-secondary sh-btn-sm"
            onClick={() => void fetchOrdersForTab(activeTab)}
            disabled={loadingList}
            title="Refresh list"
          >
            <RotateCw size={14} strokeWidth={1.75} />
            <span>Refresh</span>
          </button>
        </div>
      </div>

      <div className="sh-content">
        <div className="sh-section-gap">
          {/* Universal Search Bar */}
          <div className="sh-card" style={{ padding: "14px 18px" }}>
            <form
              onSubmit={(e) => {
                e.preventDefault();
                void loadOrderDetail(searchQuery);
              }}
              style={{ display: "flex", gap: 10, alignItems: "center" }}
            >
              <Search size={16} strokeWidth={2} style={{ color: "#737373", flexShrink: 0 }} />
              <input
                type="text"
                className="sh-input"
                placeholder="Search order number or numerical ID (e.g. ORD-101 or 42)..."
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
                style={{ flex: 1, border: "none", background: "transparent", padding: 0, boxShadow: "none" }}
              />
              <button
                type="submit"
                className="sh-btn sh-btn-primary sh-btn-sm"
                disabled={loadingDetail || !searchQuery.trim()}
              >
                {loadingDetail ? "Searching..." : "Lookup Delivery"}
              </button>
              {selectedOrder && (
                <button
                  type="button"
                  className="sh-btn sh-btn-secondary sh-btn-sm"
                  onClick={() => {
                    setSelectedOrder(null);
                    setSearchQuery("");
                  }}
                  title="Clear selected order"
                >
                  <X size={14} />
                </button>
              )}
            </form>
          </div>

          {/* Selected Order Detail Pane (when viewed) */}
          {selectedOrder && (
            <div className="sh-card" style={{ padding: 0, border: "1px solid #171717" }}>
              <div
                style={{
                  padding: "14px 18px",
                  background: "#171717",
                  color: "#ffffff",
                  display: "flex",
                  justifyContent: "space-between",
                  alignItems: "center",
                }}
              >
                <div>
                  <span style={{ fontSize: 11, textTransform: "uppercase", letterSpacing: "0.05em", color: "#a3a3a3" }}>
                    Delivery Details
                  </span>
                  <div style={{ fontSize: 16, fontWeight: 700 }}>
                    {selectedOrder.orderNumber}{" "}
                    <span style={{ fontSize: 12, fontWeight: 400, color: "#a3a3a3" }}>#{selectedOrder.orderId}</span>
                  </div>
                </div>
                <div style={{ display: "flex", alignItems: "center", gap: 8 }}>
                  {(() => {
                    const b = statusBadge(selectedOrder.orderStatus);
                    return (
                      <span
                        style={{
                          background: b.bg,
                          color: b.text,
                          border: `1px solid ${b.border}`,
                          padding: "3px 8px",
                          borderRadius: 4,
                          fontSize: 11,
                          fontWeight: 700,
                        }}
                      >
                        {b.label}
                      </span>
                    );
                  })()}
                  <button
                    type="button"
                    onClick={() => setSelectedOrder(null)}
                    style={{ background: "transparent", border: "none", color: "#a3a3a3", cursor: "pointer" }}
                  >
                    <X size={16} />
                  </button>
                </div>
              </div>

              <div style={{ padding: "18px", display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(280px, 1fr))", gap: 20 }}>
                {/* Column 1: Recipient & Address */}
                <div>
                  <h3 style={{ fontSize: 12, fontWeight: 700, textTransform: "uppercase", color: "#737373", margin: "0 0 10px 0" }}>
                    Recipient & Delivery Destination
                  </h3>
                  <div style={{ fontSize: 14, fontWeight: 700, color: "#171717" }}>
                    {selectedOrder.customerName || "Customer"}
                  </div>
                  {selectedOrder.customerPhone && (
                    <div style={{ marginTop: 4, display: "flex", alignItems: "center", gap: 6 }}>
                      <Phone size={13} style={{ color: "#737373" }} />
                      <a
                        href={`tel:${selectedOrder.customerPhone}`}
                        style={{ fontSize: 13, color: "#171717", textDecoration: "underline", fontWeight: 600 }}
                      >
                        {selectedOrder.customerPhone}
                      </a>
                    </div>
                  )}
                  <div style={{ marginTop: 8, display: "flex", alignItems: "flex-start", gap: 6, fontSize: 13, color: "#404040" }}>
                    <MapPin size={14} style={{ color: "#737373", flexShrink: 0, marginTop: 2 }} />
                    <span>{selectedOrder.shippingAddress || "Address on record"}</span>
                  </div>
                  <div style={{ marginTop: 12, fontSize: 12, color: "#737373" }}>
                    <div>Expected By: <strong>{fmtTime(selectedOrder.expectedDeliveryAt)}</strong></div>
                    {selectedOrder.pickedUpAt && <div>Picked Up: {fmtTime(selectedOrder.pickedUpAt)}</div>}
                    {selectedOrder.deliveredAt && <div style={{ color: "#166534" }}>Delivered At: {fmtTime(selectedOrder.deliveredAt)}</div>}
                    {selectedOrder.failedAt && <div style={{ color: "#991b1b" }}>Failed At: {fmtTime(selectedOrder.failedAt)} (Reason: {selectedOrder.failureReason})</div>}
                  </div>
                </div>

                {/* Column 2: Order Items */}
                <div>
                  <h3 style={{ fontSize: 12, fontWeight: 700, textTransform: "uppercase", color: "#737373", margin: "0 0 10px 0" }}>
                    Package Contents ({selectedOrder.items?.length || 0} items)
                  </h3>
                  {(!selectedOrder.items || selectedOrder.items.length === 0) ? (
                    <div style={{ fontSize: 12, color: "#737373" }}>No item detail available</div>
                  ) : (
                    <div style={{ border: "1px solid var(--sh-border)", borderRadius: 4, overflow: "hidden" }}>
                      <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12 }}>
                        <tbody>
                          {selectedOrder.items.map((item, idx) => (
                            <tr key={idx} style={{ borderBottom: idx < selectedOrder.items!.length - 1 ? "1px solid var(--sh-border)" : "none" }}>
                              <td style={{ padding: "8px 10px", fontWeight: 600, color: "#171717" }}>
                                {item.productName}
                                {item.size && <span style={{ fontSize: 11, color: "#737373", marginLeft: 6 }}>Size: {item.size}</span>}
                              </td>
                              <td style={{ padding: "8px 10px", textAlign: "right", color: "#525252", fontWeight: 600 }}>
                                x{item.quantity}
                              </td>
                            </tr>
                          ))}
                        </tbody>
                      </table>
                    </div>
                  )}
                </div>

                {/* Column 3: Immediate Actions */}
                <div>
                  <h3 style={{ fontSize: 12, fontWeight: 700, textTransform: "uppercase", color: "#737373", margin: "0 0 10px 0" }}>
                    Next Action
                  </h3>

                  {selectedOrder.shipperUserId == null ? (
                    <div>
                      <p style={{ fontSize: 12, color: "#737373", margin: "0 0 10px 0" }}>This order is unassigned. Claim it to take responsibility for delivery.</p>
                      <button
                        type="button"
                        className="sh-btn sh-btn-primary"
                        style={{ width: "100%", fontWeight: 600 }}
                        disabled={actionBusy}
                        onClick={() => void handleClaim(selectedOrder.orderId)}
                      >
                        <Check size={14} style={{ marginRight: 6 }} /> Claim Delivery
                      </button>
                    </div>
                  ) : selectedOrder.orderStatus === "completed" ? (
                    <div style={{ padding: "12px", background: "#f0fdf4", border: "1px solid #bbf7d0", borderRadius: 4, color: "#166534", fontSize: 13 }}>
                      <CheckCircle2 size={16} style={{ display: "inline", marginRight: 6 }} />
                      Delivery has been successfully completed.
                    </div>
                  ) : selectedOrder.orderStatus === "cancelled" ? (
                    <div style={{ padding: "12px", background: "#fef2f2", border: "1px solid #fecaca", borderRadius: 4, color: "#991b1b", fontSize: 13 }}>
                      <XCircle size={16} style={{ display: "inline", marginRight: 6 }} />
                      Order cancelled / delivery reported failed.
                    </div>
                  ) : (
                    <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
                      {selectedOrder.pickedUpAt == null && (
                        <button
                          type="button"
                          className="sh-btn sh-btn-secondary"
                          style={{ width: "100%", fontWeight: 600 }}
                          disabled={actionBusy}
                          onClick={() => void handleStatusUpdate("PICKED_UP")}
                        >
                          <Truck size={14} style={{ marginRight: 6 }} /> Confirm Package Picked Up
                        </button>
                      )}

                      <button
                        type="button"
                        className="sh-btn sh-btn-primary"
                        style={{ width: "100%", fontWeight: 700, background: "#166534", borderColor: "#166534" }}
                        disabled={actionBusy}
                        onClick={() => void handleStatusUpdate("DELIVERED")}
                      >
                        <CheckCircle2 size={14} style={{ marginRight: 6 }} /> Mark Delivered
                      </button>

                      <button
                        type="button"
                        className="sh-btn sh-btn-secondary"
                        style={{ width: "100%", color: "#991b1b", borderColor: "#fecaca" }}
                        disabled={actionBusy}
                        onClick={() => setShowFailureModal(true)}
                      >
                        <AlertTriangle size={14} style={{ marginRight: 6 }} /> Report Delivery Failure
                      </button>
                    </div>
                  )}
                </div>
              </div>
            </div>
          )}

          {/* Delivery Operations Table with Tabs */}
          <div className="sh-card" style={{ padding: 0 }}>
            {/* Tab navigation */}
            <div style={{ display: "flex", borderBottom: "1px solid var(--sh-border)", background: "#fbfbfb" }}>
              <button
                type="button"
                onClick={() => setActiveTab("active")}
                style={{
                  padding: "12px 18px",
                  fontSize: 13,
                  fontWeight: activeTab === "active" ? 700 : 500,
                  color: activeTab === "active" ? "#171717" : "#737373",
                  background: activeTab === "active" ? "#ffffff" : "transparent",
                  border: "none",
                  borderBottom: activeTab === "active" ? "2px solid #171717" : "2px solid transparent",
                  cursor: "pointer",
                }}
              >
                My Deliveries (Active)
              </button>
              <button
                type="button"
                onClick={() => setActiveTab("available")}
                style={{
                  padding: "12px 18px",
                  fontSize: 13,
                  fontWeight: activeTab === "available" ? 700 : 500,
                  color: activeTab === "available" ? "#171717" : "#737373",
                  background: activeTab === "available" ? "#ffffff" : "transparent",
                  border: "none",
                  borderBottom: activeTab === "available" ? "2px solid #171717" : "2px solid transparent",
                  cursor: "pointer",
                }}
              >
                Available for Pickup
              </button>
              <button
                type="button"
                onClick={() => setActiveTab("history")}
                style={{
                  padding: "12px 18px",
                  fontSize: 13,
                  fontWeight: activeTab === "history" ? 700 : 500,
                  color: activeTab === "history" ? "#171717" : "#737373",
                  background: activeTab === "history" ? "#ffffff" : "transparent",
                  border: "none",
                  borderBottom: activeTab === "history" ? "2px solid #171717" : "2px solid transparent",
                  cursor: "pointer",
                }}
              >
                Delivery History
              </button>
            </div>

            {loadingList ? (
              <div style={{ padding: "40px", textAlign: "center", color: "#737373", fontSize: 13 }}>Loading deliveries...</div>
            ) : orders.length === 0 ? (
              <div style={{ padding: "40px 18px", textAlign: "center", color: "#737373", fontSize: 13 }}>
                {activeTab === "active"
                  ? "No active deliveries assigned to you."
                  : activeTab === "available"
                  ? "No unassigned orders ready for pickup."
                  : "No completed delivery records."}
              </div>
            ) : (
              <div style={{ overflowX: "auto" }}>
                <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 13, textAlign: "left" }}>
                  <thead>
                    <tr style={{ borderBottom: "1px solid var(--sh-border)", background: "#fbfbfb", color: "#737373", fontSize: 11, textTransform: "uppercase" }}>
                      <th style={{ padding: "10px 18px" }}>Order</th>
                      <th style={{ padding: "10px 18px" }}>Customer</th>
                      <th style={{ padding: "10px 18px" }}>Destination Address</th>
                      <th style={{ padding: "10px 18px" }}>
                        {activeTab === "history" ? "Delivered / Failed" : "Expected By"}
                      </th>
                      <th style={{ padding: "10px 18px" }}>Status</th>
                      <th style={{ padding: "10px 18px", textAlign: "right" }}>Action</th>
                    </tr>
                  </thead>
                  <tbody>
                    {orders.map((o) => {
                      const b = statusBadge(o.orderStatus);
                      return (
                        <tr key={o.orderId} style={{ borderBottom: "1px solid var(--sh-border)" }}>
                          <td style={{ padding: "12px 18px", verticalAlign: "top" }}>
                            <span style={{ fontWeight: 700, color: "#171717" }}>{o.orderNumber}</span>
                            <div style={{ fontSize: 11, color: "#737373" }}>#{o.orderId}</div>
                          </td>
                          <td style={{ padding: "12px 18px", verticalAlign: "top" }}>
                            <div style={{ fontWeight: 600, color: "#171717" }}>{o.customerName || "Customer"}</div>
                            {o.customerPhone && (
                              <div style={{ fontSize: 11, color: "#737373" }}>{o.customerPhone}</div>
                            )}
                          </td>
                          <td style={{ padding: "12px 18px", verticalAlign: "top", maxWidth: 280 }}>
                            <div style={{ fontSize: 12, color: "#404040" }}>{o.shippingAddress || "On record"}</div>
                          </td>
                          <td style={{ padding: "12px 18px", verticalAlign: "top" }}>
                            {activeTab === "history" ? (
                              <div style={{ fontSize: 12, color: "#171717" }}>
                                {fmtTime(o.deliveredAt || o.failedAt)}
                              </div>
                            ) : (
                              <div style={{ fontSize: 12, color: "#171717" }}>
                                {fmtTime(o.expectedDeliveryAt)}
                              </div>
                            )}
                          </td>
                          <td style={{ padding: "12px 18px", verticalAlign: "top" }}>
                            <span
                              style={{
                                display: "inline-block",
                                padding: "2px 8px",
                                borderRadius: 4,
                                fontSize: 11,
                                fontWeight: 700,
                                background: b.bg,
                                color: b.text,
                                border: `1px solid ${b.border}`,
                              }}
                            >
                              {b.label}
                            </span>
                          </td>
                          <td style={{ padding: "12px 18px", textAlign: "right", verticalAlign: "top" }}>
                            {activeTab === "available" ? (
                              <button
                                type="button"
                                className="sh-btn sh-btn-primary sh-btn-sm"
                                disabled={actionBusy}
                                onClick={() => void handleClaim(o.orderId)}
                                style={{ fontWeight: 600 }}
                              >
                                Claim Delivery
                              </button>
                            ) : (
                              <button
                                type="button"
                                className="sh-btn sh-btn-secondary sh-btn-sm"
                                onClick={() => {
                                  setSearchQuery(o.orderNumber);
                                  void loadOrderDetail(o.orderNumber);
                                }}
                                style={{ fontWeight: 600 }}
                              >
                                Manage
                              </button>
                            )}
                          </td>
                        </tr>
                      );
                    })}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </div>
      </div>

      {/* Failure Reason Modal */}
      {showFailureModal && selectedOrder && (
        <div style={{ position: "fixed", inset: 0, zIndex: 999, background: "rgba(0,0,0,0.5)", display: "flex", alignItems: "center", justifyContent: "center", padding: 16 }}>
          <div style={{ background: "#ffffff", width: "100%", maxWidth: 440, borderRadius: 6, border: "1px solid var(--sh-border)", padding: 20 }}>
            <div style={{ display: "flex", alignItems: "center", gap: 10, marginBottom: 12, color: "#b91c1c" }}>
              <AlertTriangle size={20} />
              <h3 style={{ fontSize: 15, fontWeight: 700, margin: 0, color: "#171717" }}>Report Delivery Failure</h3>
            </div>
            <p style={{ fontSize: 13, color: "#525252", margin: "0 0 16px 0" }}>
              Reporting order #{selectedOrder.orderNumber} as failed will cancel delivery and release reserved stock.
            </p>

            <div style={{ marginBottom: 14 }}>
              <label style={{ display: "block", fontSize: 12, fontWeight: 600, color: "#171717", marginBottom: 6 }}>
                Primary Failure Reason *
              </label>
              <select
                className="sh-select"
                value={failureReason}
                onChange={(e) => setFailureReason(e.target.value)}
                style={{ width: "100%" }}
              >
                <option value="">Select reason...</option>
                <option value="Customer unreachable after 3 attempts">Customer unreachable after 3 attempts</option>
                <option value="Incorrect or incomplete address">Incorrect or incomplete address</option>
                <option value="Customer refused package">Customer refused package</option>
                <option value="Package damaged in transit">Package damaged in transit</option>
                <option value="Other delivery failure">Other delivery failure</option>
              </select>
            </div>

            <div style={{ marginBottom: 18 }}>
              <label style={{ display: "block", fontSize: 12, fontWeight: 600, color: "#171717", marginBottom: 6 }}>
                Additional Notes
              </label>
              <textarea
                className="sh-textarea"
                rows={3}
                placeholder="Details of delivery attempt..."
                value={failureNote}
                onChange={(e) => setFailureNote(e.target.value)}
                style={{ width: "100%" }}
              />
            </div>

            <div style={{ display: "flex", justifyContent: "flex-end", gap: 10 }}>
              <button
                type="button"
                className="sh-btn sh-btn-secondary"
                disabled={actionBusy}
                onClick={() => setShowFailureModal(false)}
              >
                Cancel
              </button>
              <button
                type="button"
                className="sh-btn"
                style={{ background: "#b91c1c", color: "#ffffff", borderColor: "#b91c1c", fontWeight: 700 }}
                disabled={actionBusy || !failureReason}
                onClick={() => void handleStatusUpdate("FAILED", failureReason, failureNote)}
              >
                {actionBusy ? "Saving..." : "Confirm Failure"}
              </button>
            </div>
          </div>
        </div>
      )}
    </>
  );
}
