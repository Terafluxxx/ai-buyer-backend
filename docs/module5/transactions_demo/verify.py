"""Use libpq environment variables to connect to an isolated module5_lab database."""
import subprocess


def run(sql, *, fail=False):
    result = subprocess.run(["psql", "-XAtq", "-v", "ON_ERROR_STOP=1", "-c", sql],
                            capture_output=True, text=True)
    if fail:
        if result.returncode == 0 or "accounts_balance_nonnegative" not in result.stderr:
            raise RuntimeError(result.stderr or "Expected balance constraint violation")
        print(result.stderr.strip())
    elif result.returncode:
        raise RuntimeError(result.stderr)
    return result.stdout.strip()


accounts = "module5_lab.accounts"


def balances():
    return run(f"SELECT string_agg(balance::text, ',' ORDER BY id) FROM {accounts}")


def expect(actual, expected):
    if actual != expected:
        raise RuntimeError(f"Expected {expected}, received {actual}")


def isolation(level):
    # Session A reads twice; session B commits between the two reads.
    a = subprocess.Popen(["psql", "-XAtq", "-v", "ON_ERROR_STOP=1"], stdin=subprocess.PIPE,
                         stdout=subprocess.PIPE, text=True, bufsize=1)
    try:
        def read(sql):
            a.stdin.write(sql + "\n")
            a.stdin.flush()
            return a.stdout.readline().strip()

        query = f"SELECT balance FROM {accounts} WHERE id=1;"
        first = read(f"BEGIN ISOLATION LEVEL {level}; " + query)
        run(f"UPDATE {accounts} SET balance=balance+10 WHERE id=1")
        second = read(query)
        expect(first, "900.00")
        expect(second, "910.00" if level == "READ COMMITTED" else "900.00")
        print(f"{level:16}  session A: {first} -> {second}; session B committed +10")
        a.stdin.write("COMMIT;\n")
        a.stdin.close()
        if a.wait():
            raise RuntimeError("Session A failed")
    finally:
        if a.poll() is None:
            a.kill()
            a.wait()
        run(f"UPDATE {accounts} SET balance=900 WHERE id=1")


if __name__ == "__main__":
    expect(balances(), "1000.00,500.00")
    transfer = (f"UPDATE {accounts} SET balance=balance-100 WHERE id=1; "
                f"UPDATE {accounts} SET balance=balance+100 WHERE id=2;")
    run("BEGIN; " + transfer + "ROLLBACK;")
    expect(balances(), "1000.00,500.00")
    print("ROLLBACK:", balances())
    run("BEGIN; " + transfer + "COMMIT;")
    expect(balances(), "900.00,600.00")
    print("COMMIT:  ", balances())
    run(f"BEGIN; UPDATE {accounts} SET balance=balance+1000 WHERE id=2; "
        f"UPDATE {accounts} SET balance=balance-1000 WHERE id=1; COMMIT;", fail=True)
    expect(balances(), "900.00,600.00")
    print("CHECK rollback:", balances())
    isolation("READ COMMITTED")
    isolation("REPEATABLE READ")
    print("Total:", run(f"SELECT sum(balance) FROM {accounts}"))
    # Restore the demonstration fixture for another run.
    run(f"UPDATE {accounts} SET balance=CASE id WHEN 1 THEN 1000 ELSE 500 END")
