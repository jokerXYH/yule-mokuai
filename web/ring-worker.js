importScripts("brain.js");
self.onmessage = ({ data }) => self.postMessage(ringAI(data, true));
