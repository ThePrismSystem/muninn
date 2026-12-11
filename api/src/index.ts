import { createApp } from "./app.js";
import { workerBundleSchema } from "./bundle.js";
import bundle from "./generated/bundle.json";

export default createApp(workerBundleSchema.parse(bundle));
