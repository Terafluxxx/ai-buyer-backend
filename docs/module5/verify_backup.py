"""Compare complete contents of two quiescent PostgreSQL databases, including sequence state."""
import hashlib
import subprocess
import sys


def query(db, sql):
    return subprocess.check_output(["psql", "-XAtq", "-v", "ON_ERROR_STOP=1", "-d", db, "-c", sql])


def manifest(db):
    objects = query(db, """SELECT format('%I.%I',n.nspname,c.relname),c.relkind FROM pg_class c
        JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname IN ('public','module5_lab')
        AND c.relkind IN ('r','S') ORDER BY 1""").decode().splitlines()
    result = {}
    for line in objects:
        table, kind = line.split("|")
        sql = (f'SELECT last_value,is_called FROM {table}' if kind == "S" else
               f'SELECT to_jsonb(t)::text FROM {table} t ORDER BY to_jsonb(t)::text COLLATE "C"')
        digest = hashlib.sha256()
        count = 0
        with subprocess.Popen(["psql", "-XAtq", "-v", "ON_ERROR_STOP=1", "-d", db, "-c", sql],
                              stdout=subprocess.PIPE) as proc:
            for row in proc.stdout:
                digest.update(row)
                count += 1
            if proc.wait():
                raise RuntimeError(f"Failed to read {table}")
        result[table] = (kind, count, digest.hexdigest())
    return result


if __name__ == "__main__":
    if len(sys.argv)!=3 or sys.argv[1]==sys.argv[2]:
        sys.exit("Usage: python3 verify_backup.py SOURCE RESTORED")
    original, restored = map(manifest, sys.argv[1:])
    if not original or original != restored:
        sys.exit("Mismatch in table contents, sequence state or object list")
    tables = [v for v in restored.values() if v[0] == "r"]
    print(f"PASS: {len(tables)} tables, {sum(v[1] for v in tables)} rows, "
          f"{len(restored)-len(tables)} sequences; SHA-256 manifests identical")
