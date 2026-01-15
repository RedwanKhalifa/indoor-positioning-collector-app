import express from "express";
import cors from "cors";
import morgan from "morgan";
import { connectDB } from "./config/db.mjs";
import positionRouter from "./routes/positionRoutes.mjs";
import snapshotRouter from "./routes/snapshotRoutes.mjs";

const app = express();

// Middleware
app.use(cors());
app.use(express.json());
app.use(morgan("dev"));

// Health check
app.get("/api/health", (req, res) => {
  res.json({ status: "ok" });
});

// Routes
app.use("/api/position", positionRouter);
app.use("/api/snapshot", snapshotRouter);

const PORT = process.env.PORT || 8000;

// Start server only after DB is connected
connectDB()
  .then(() => {
    app.listen(PORT, () => {
      console.log(`Server listening on port ${PORT}`);
    });
  })
  .catch((err) => {
    console.error("Failed to connect to MongoDB", err);
    process.exit(1);
  });