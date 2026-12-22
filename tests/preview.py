"""Interface avec un faux moteur : python tests/preview.py, puis http://localhost:8123"""
import http.server
from pathlib import Path

root = Path(__file__).resolve().parent.parent

class Handler(http.server.SimpleHTTPRequestHandler):
    def translate_path(self, path):
        name = path.split('?')[0].lstrip('/')
        return str(root / 'tests/mock.js') if name == 'mock.js' else str(root / 'ui' / (name or 'index.html'))

    def do_GET(self):
        if self.path.split('?')[0] != '/':
            return super().do_GET()
        body = (root / 'ui/index.html').read_text(encoding='utf-8').replace('<script src="icons', '<script src="mock.js"></script><script src="icons').encode()
        self.send_response(200)
        self.send_header('Content-Type', 'text/html; charset=utf-8')
        self.send_header('Cache-Control', 'no-store')
        self.end_headers()
        self.wfile.write(body)

http.server.ThreadingHTTPServer(('127.0.0.1', 8123), Handler).serve_forever()
