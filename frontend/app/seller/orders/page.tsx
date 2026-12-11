"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { useRouter } from "next/navigation";
import { getUser, subscribeToAuthChanges } from "@/lib/auth";
import toast from "react-hot-toast";
import { Search, RotateCw, Download, Package, MapPin, User as UserIcon } from "lucide-react";

type SellerOrder = {
  orderNumber: string;
  productId: string;
  productName: string;
  quantity: number;
  lineTotal: number;
  orderStatus: string;
  paymentStatus: string;
  customerName?: string;
  shippingAddress?: string;
  createdAt: string;
};

const ORDER_STATUSES = ["ALL", "PENDING", "PROCESSING", "SHIPPED", "DELIVERED", "CANCELLED"];

export default function SellerOrdersPage() {
  const router = useRouter();
  const token = getUser();
  const [loading, setLoading] = useState(true);
  const [orders, setOrders] = useState<SellerOrder[]>([]);
  const [statusFilter, setStatusFilter] = useState("ALL");
  const [search, setSearch] = useState("");

  const fetchOrders = useCallback(async (status?: string) => {
    if (!token) return;
    try {
      const qs = status && status !== "ALL" ? `?status=${status}` : "";
      const response = await fetch(`/api/v1/seller/orders${qs}`);
      const data = await response.json();
      if (!response.ok) throw new Error(data?.message || "Failed to fetch orders");
      setOrders(data?.data || []);
    } catch (error: unknown) {
      toast.error(error instanceof Error ? error.message : "Failed to fetch orders");
    } finally {
      setLoading(false);
    }
  }, [token]);

  const syncUser = useCallback(() => {
    const currentUser = getUser();
    if (!currentUser) {
      router.replace("/login?returnTo=/seller/orders");
      return;
    }
    if (currentUser.role !== "seller" && currentUser.role !== "admin") {
      router.replace("/profile");
      return;
    }
    void fetchOrders(statusFilter !== "ALL" ? statusFilter : undefined);
  }, [fetchOrders, router, statusFilter]);

  useEffect(() => {
    syncUser();
    return subscribeToAuthChanges(syncUser);
  }, [syncUser]);

  const filtered = useMemo(() => {
    if (!search.trim()) return orders;
    const q = search.toLowerCase();
    return orders.filter(
      (o) =>
        o.orderNumber?.toLowerCase().includes(q) ||
        o.productName?.toLowerCase().includes(q) ||
        o.customerName?.toLowerCase().includes(q) ||
        o.shippingAddress?.toLowerCase().includes(q) ||
        o.productId?.toLowerCase().includes(q)
    );
  }, [orders, search]);

  const totalRevenue = filtered.reduce((s, o) => s + (o.lineTotal || 0), 0);
  const totalUnits = filtered.reduce((s, o) => s + (o.quantity || 0), 0);

  const exportCsv = () => {
    const header = "Order Number,Product ID,Product Name,Quantity,Line Total,Customer Name,Shipping Address,Order Status,Payment Status,Date";
    const rows = filtered.map((o) =>
      [
        o.orderNumber,
        o.productId,
        `"${o.productName?.replace(/"/g, '""') || ""}"`,
        o.quantity,
        o.lineTotal,
        `"${o.customerName?.replace(/"/g, '""') || ""}"`,
        `"${o.shippingAddress?.replace(/"/g, '""') || ""}"`,
        o.orderStatus,
        o.paymentStatus,
        o.createdAt ? new Date(o.createdAt).toLocaleString() : "",
      ].join(",")
    );
    const csv = [header, ...rows].join("\n");
    const blob = new Blob([csv], { type: "text/csv;charset=utf-8;" });
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = `seller-orders-${new Date().toISOString().slice(0, 10)}.csv`;
    a.click();
    URL.revokeObjectURL(url);
  };

  const statusBadge = (status: string, type: "order" | "payment") => {
    const s = (status || "").toUpperCase();
    let bg = "#f5f5f4", text = "#525252", border = "#e5e5e5";
    if (type === "order") {
      if (["DELIVERED", "COMPLETED"].includes(s)) {
        bg = "#f0fdf4"; text = "#166534"; border = "#bbf7d0";
      } else if (["PROCESSING", "SHIPPED"].includes(s)) {
        bg = "#fefce8"; text = "#854d0e"; border = "#fef08a";
      } else if (["CANCELLED", "FAILED"].includes(s)) {
        bg = "#fef2f2"; text = "#991b1b"; border = "#fecaca";
      }
    } else {
      if (["PAID", "AUTHORIZED"].includes(s)) {
        bg = "#f0fdf4"; text = "#166534"; border = "#bbf7d0";
      } else if (["PENDING", "PENDING_PAYMENT"].includes(s)) {
        bg = "#fefce8"; text = "#854d0e"; border = "#fef08a";
      } else if (["REFUNDED", "FAILED"].includes(s)) {
        bg = "#fef2f2"; text = "#991b1b"; border = "#fecaca";
      }
    }
    return { bg, text, border, label: s.replace(/_/g, " ") };
  };

  return (
    <div style={{ maxWidth: 1200, margin: "0 auto", padding: "24px 20px" }}>
      {/* Header */}
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "flex-start", marginBottom: 20, flexWrap: "wrap", gap: 12 }}>
        <div>
          <h1 style={{ fontSize: 20, fontWeight: 700, color: "#171717", margin: 0 }}>Customer Orders</h1>
          <p style={{ fontSize: 13, color: "#737373", margin: "3px 0 0 0" }}>Orders placed by customers for your store products</p>
        </div>
        <div style={{ display: "flex", gap: 8, alignItems: "center" }}>
          <button
            type="button"
            onClick={exportCsv}
            disabled={filtered.length === 0}
            style={{ display: "flex", alignItems: "center", gap: 6, padding: "7px 12px", fontSize: 12, fontWeight: 600, borderRadius: 4, border: "1px solid #e5e5e5", background: "#ffffff", color: "#171717", cursor: "pointer" }}
          >
            <Download size={13} /> Export CSV
          </button>
          <button
            type="button"
            onClick={() => void fetchOrders(statusFilter !== "ALL" ? statusFilter : undefined)}
            style={{ display: "flex", alignItems: "center", gap: 6, padding: "7px 12px", fontSize: 12, fontWeight: 600, borderRadius: 4, border: "1px solid #e5e5e5", background: "#ffffff", color: "#171717", cursor: "pointer" }}
          >
            <RotateCw size={13} /> Refresh
          </button>
        </div>
      </div>

      {/* Summary KPI Strip */}
      <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(180px, 1fr))", border: "1px solid #e5e5e5", borderRadius: 4, background: "#ffffff", marginBottom: 20 }}>
        <div style={{ padding: "14px 18px", borderRight: "1px solid #e5e5e5" }}>
          <div style={{ fontSize: 11, fontWeight: 700, textTransform: "uppercase", color: "#737373" }}>Filtered Orders</div>
          <div style={{ fontSize: 22, fontWeight: 700, color: "#171717", marginTop: 4 }}>{filtered.length}</div>
        </div>
        <div style={{ padding: "14px 18px", borderRight: "1px solid #e5e5e5" }}>
          <div style={{ fontSize: 11, fontWeight: 700, textTransform: "uppercase", color: "#737373" }}>Total Volume</div>
          <div style={{ fontSize: 22, fontWeight: 700, color: "#171717", marginTop: 4 }}>${totalRevenue.toFixed(2)}</div>
        </div>
        <div style={{ padding: "14px 18px" }}>
          <div style={{ fontSize: 11, fontWeight: 700, textTransform: "uppercase", color: "#737373" }}>Units Ordered</div>
          <div style={{ fontSize: 22, fontWeight: 700, color: "#171717", marginTop: 4 }}>{totalUnits}</div>
        </div>
      </div>

      {/* Filters & Search */}
      <div style={{ display: "flex", gap: 12, flexWrap: "wrap", marginBottom: 16, alignItems: "center", justifyContent: "space-between" }}>
        <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
          {ORDER_STATUSES.map((s) => (
            <button
              key={s}
              type="button"
              onClick={() => {
                setStatusFilter(s);
                void fetchOrders(s !== "ALL" ? s : undefined);
              }}
              style={{
                padding: "6px 12px",
                borderRadius: 4,
                border: "1px solid",
                borderColor: statusFilter === s ? "#171717" : "#e5e5e5",
                background: statusFilter === s ? "#171717" : "#ffffff",
                color: statusFilter === s ? "#ffffff" : "#525252",
                fontWeight: 600,
                fontSize: 12,
                cursor: "pointer",
              }}
            >
              {s === "ALL" ? "All Orders" : s.replace(/_/g, " ")}
            </button>
          ))}
        </div>

        <div style={{ position: "relative", minWidth: 260 }}>
          <Search size={14} style={{ position: "absolute", left: 10, top: "50%", transform: "translateY(-50%)", color: "#737373" }} />
          <input
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Search order #, customer, address..."
            style={{
              width: "100%",
              padding: "7px 10px 7px 30px",
              fontSize: 12,
              borderRadius: 4,
              border: "1px solid #e5e5e5",
              background: "#ffffff",
              color: "#171717",
            }}
          />
        </div>
      </div>

      {/* Orders Table */}
      <div style={{ border: "1px solid #e5e5e5", borderRadius: 4, background: "#ffffff", overflow: "hidden" }}>
        {loading ? (
          <div style={{ padding: "40px", textAlign: "center", color: "#737373", fontSize: 13 }}>Loading orders...</div>
        ) : filtered.length === 0 ? (
          <div style={{ padding: "40px 20px", textAlign: "center", color: "#737373" }}>
            <Package size={32} strokeWidth={1.5} style={{ margin: "0 auto 8px auto", color: "#a3a3a3" }} />
            <div style={{ fontWeight: 600, fontSize: 14, color: "#171717" }}>No orders match criteria</div>
            <p style={{ fontSize: 12, marginTop: 4 }}>Orders containing your products will appear here once placed by customers.</p>
          </div>
        ) : (
          <div style={{ overflowX: "auto" }}>
            <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 13, textAlign: "left" }}>
              <thead>
                <tr style={{ background: "#fafafa", borderBottom: "1px solid #e5e5e5", fontSize: 11, textTransform: "uppercase", color: "#737373" }}>
                  <th style={{ padding: "10px 16px" }}>Order</th>
                  <th style={{ padding: "10px 16px" }}>Customer & Shipping Address</th>
                  <th style={{ padding: "10px 16px" }}>Product & SKU</th>
                  <th style={{ padding: "10px 16px", textAlign: "center" }}>Qty</th>
                  <th style={{ padding: "10px 16px" }}>Total</th>
                  <th style={{ padding: "10px 16px" }}>Fulfillment</th>
                  <th style={{ padding: "10px 16px" }}>Payment</th>
                  <th style={{ padding: "10px 16px" }}>Date</th>
                </tr>
              </thead>
              <tbody>
                {filtered.map((order, idx) => {
                  const ob = statusBadge(order.orderStatus, "order");
                  const pb = statusBadge(order.paymentStatus, "payment");
                  return (
                    <tr key={`${order.orderNumber}-${idx}`} style={{ borderBottom: "1px solid #e5e5e5" }}>
                      <td style={{ padding: "12px 16px", verticalAlign: "top" }}>
                        <span style={{ fontWeight: 700, color: "#171717" }}>#{order.orderNumber}</span>
                      </td>
                      <td style={{ padding: "12px 16px", verticalAlign: "top", maxWidth: 260 }}>
                        <div style={{ fontWeight: 600, color: "#171717" }}>{order.customerName || "Customer"}</div>
                        <div style={{ fontSize: 12, color: "#525252", marginTop: 2 }}>{order.shippingAddress || "Address on file"}</div>
                      </td>
                      <td style={{ padding: "12px 16px", verticalAlign: "top" }}>
                        <div style={{ fontWeight: 600, color: "#171717" }}>{order.productName}</div>
                        <div style={{ fontSize: 11, color: "#737373", marginTop: 1 }}>ID: {order.productId}</div>
                      </td>
                      <td style={{ padding: "12px 16px", verticalAlign: "top", textAlign: "center", fontWeight: 700, color: "#171717" }}>
                        {order.quantity}
                      </td>
                      <td style={{ padding: "12px 16px", verticalAlign: "top", fontWeight: 700, color: "#171717" }}>
                        ${(order.lineTotal ?? 0).toFixed(2)}
                      </td>
                      <td style={{ padding: "12px 16px", verticalAlign: "top" }}>
                        <span style={{ padding: "3px 8px", borderRadius: 3, fontSize: 11, fontWeight: 700, background: ob.bg, color: ob.text, border: `1px solid ${ob.border}`, display: "inline-block" }}>
                          {ob.label}
                        </span>
                      </td>
                      <td style={{ padding: "12px 16px", verticalAlign: "top" }}>
                        <span style={{ padding: "3px 8px", borderRadius: 3, fontSize: 11, fontWeight: 700, background: pb.bg, color: pb.text, border: `1px solid ${pb.border}`, display: "inline-block" }}>
                          {pb.label}
                        </span>
                      </td>
                      <td style={{ padding: "12px 16px", verticalAlign: "top", fontSize: 12, color: "#737373", whiteSpace: "nowrap" }}>
                        {order.createdAt ? new Date(order.createdAt).toLocaleDateString() : "—"}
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
  );
}
