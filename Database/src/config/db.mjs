import { MongoClient } from "mongodb";
import dotenv from "dotenv";

dotenv.config();

const uri = process.env.MONGO_URI || "mongodb://localhost:27017";
const dbName = process.env.MONGO_DB_NAME || "indoor_localization";

let client;
let db;

/**
 * Connect to MongoDB (singleton).
 */
export async function connectDB() {
  if (db) {
    return { client, db };
  }

  client = new MongoClient(uri);
  await client.connect();
  db = client.db(dbName);

  console.log(`Connected to MongoDB at ${uri}, db: ${dbName}`);
  return { client, db };
}

/**
 * Get the previously-initialized database instance.
 */
export function getDB() {
  if (!db) {
    throw new Error("Database not initialized. Call connectDB() first.");
  }
  return db;
}