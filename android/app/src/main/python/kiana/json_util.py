try:
    import orjson
    def json_dumps(obj):
        return orjson.dumps(obj).decode()
    def json_loads(s):
        return orjson.loads(s)
except ImportError:
    import json
    def json_dumps(obj):
        return json.dumps(obj, ensure_ascii=False)
    def json_loads(s):
        return json.loads(s)
