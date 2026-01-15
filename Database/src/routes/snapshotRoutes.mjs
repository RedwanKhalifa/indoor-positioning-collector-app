import { Router } from "express";
import { getDB } from "../config/db.mjs";

const router = Router();

/**
 * POST /api/snapshot
 * Save a full sensor + BLE snapshot.
 * Body can be flexible but must include phone_id.
 */
router.post("/", async (req, res) => {
  try {
    const body = req.body || {};

    if (!body.phone_id) {
      return res.status(400).json({
        success: false,
        message: "phone_id is required",
      });
    }

    const db = getDB();

    const doc = {
      ...body,
      timestamp: body.timestamp ? new Date(body.timestamp) : new Date(),
    };

    const result = await db.collection("snapshots").insertOne(doc);

    res.json({
      success: true,
      id: result.insertedId,
    });
  } catch (error) {
    console.error("Error in POST /api/snapshot:", error);
    res.status(500).json({
      success: false,
      message: "Internal server error",
    });
  }
});

/**
 * GET /api/snapshot
 * Fetch recent snapshots, optionally filtered by phone_id.
 */
router.get("/", async (req, res) => {
  try {
    const { phone_id, limit = 50 } = req.query;
    const db = getDB();

    const query = {};
    if (phone_id) {
      query.phone_id = phone_id;
    }

    const docs = await db
      .collection("snapshots")
      .find(query)
      .sort({ timestamp: -1 })
      .limit(Number(limit))
      .toArray();

    res.json(docs);
  } catch (error) {
    console.error("Error in GET /api/snapshot:", error);
    res.status(500).json({
      success: false,
      message: "Internal server error",
    });
  }
});

export default router;