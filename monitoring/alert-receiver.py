import json
from http.server import BaseHTTPRequestHandler, HTTPServer


class Receiver(BaseHTTPRequestHandler):
    def do_POST(self):
        if self.path != "/alerts":
            self.send_error(404)
            return
        try:
            size = int(self.headers.get("Content-Length", "0"))
            if not 0 < size <= 1024 * 1024:
                self.send_error(413)
                return
            notification = json.loads(self.rfile.read(size))
            if notification["status"] not in {"firing", "resolved"}:
                raise ValueError("Invalid status")
            summary = {
                "status": notification["status"],
                "alerts": [alert["labels"]["alertname"] for alert in notification["alerts"]],
            }
        except (ValueError, KeyError, TypeError):
            self.send_error(400)
            return

        print(json.dumps(summary))
        self.send_response(204)
        self.end_headers()


if __name__ == "__main__":
    HTTPServer(("0.0.0.0", 8080), Receiver).serve_forever()
