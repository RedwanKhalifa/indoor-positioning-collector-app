import { Router } from "express";
import { getDB } from "../config/db.mjs";

const router = Router();

/**
 * POST /api/position
 * Save a single position sample.
 */
router.post("/", async (req, res) => {
  try {
    const { phone_id, x, y, floor, label, timestamp } = req.body;

    if (!phone_id || x === undefined || y === undefined) {
      return res.status(400).json({
        success: false,
        message: "phone_id, x, and y are required",
      });
    }

    const db = getDB();

    const doc = {
      phone_id,
      x,
      y,
      floor: floor ?? null,
      label: label ?? null,
      timestamp: timestamp ? new Date(timestamp) : new Date(),
    };

    const result = await db.collection("positions").insertOne(doc);

    res.json({
      success: true,
      id: result.insertedId,
    });
  } catch (error) {
    console.error("Error in POST /api/position:", error);
    res.status(500).json({
      success: false,
      message: "Internal server error",
    });
  }
});

/**
 * GET /api/position
 * Fetch recent positions, optionally filtered by phone_id.
 */
router.get("/", async (req, res) => {
  try {
    const { phone_id, limit = 100 } = req.query;
    const db = getDB();

    const query = {};
    if (phone_id) {
      query.phone_id = phone_id;
    }

    const docs = await db
      .collection("positions")
      .find(query)
      .sort({ timestamp: -1 })
      .limit(Number(limit))
      .toArray();

    res.json(docs);
  } catch (error) {
    console.error("Error in GET /api/position:", error);
    res.status(500).json({
      success: false,
      message: "Internal server error",
    });
  }
});

export default router;