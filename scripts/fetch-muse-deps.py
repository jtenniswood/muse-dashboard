"""Fetch the pinned JARs the launcher build uses from Maven Central."""

from argparse import ArgumentParser
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from tempfile import NamedTemporaryFile
from urllib.request import urlopen
import shutil

DEPENDENCIES = [
    ("org.jetbrains.kotlin", "kotlin-compiler-embeddable", "2.1.21"),
    ("org.jetbrains.kotlin", "kotlin-stdlib", "2.1.21"),
    ("org.jetbrains.kotlin", "kotlin-script-runtime", "2.1.21"),
    ("org.jetbrains.kotlin", "kotlin-reflect", "1.6.10"),
    ("org.jetbrains.kotlin", "kotlin-daemon-embeddable", "2.1.21"),
    ("org.jetbrains.intellij.deps", "trove4j", "1.0.20200330"),
    ("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.8.0"),
    ("org.jetbrains", "annotations", "13.0"),
    ("org.bouncycastle", "bcprov-jdk15to18", "1.87"),
    ("org.bouncycastle", "bcpkix-jdk15to18", "1.87"),
    ("org.bouncycastle", "bcutil-jdk15to18", "1.87"),
    ("com.squareup.okhttp3", "okhttp", "4.12.0"),
    ("com.squareup.okio", "okio-jvm", "3.6.0"),
    ("com.google.zxing", "core", "3.5.3"),
    ("org.nanohttpd", "nanohttpd", "2.3.1"),
]


def main():
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("directory", type=Path)
    directory = parser.parse_args().directory
    directory.mkdir(parents=True, exist_ok=True)

    def fetch(dependency):
        group, artifact, version = dependency
        path = f"{group.replace('.', '/')}/{artifact}/{version}/{artifact}-{version}.jar"
        with NamedTemporaryFile(dir=directory, delete=False) as temporary:
            temporary_path = Path(temporary.name)
            try:
                with urlopen(f"https://repo.maven.apache.org/maven2/{path}", timeout=60) as response:
                    shutil.copyfileobj(response, temporary)
                temporary.close()
                temporary_path.replace(directory / ("zxing-core.jar" if group == "com.google.zxing" else f"{artifact}.jar"))
            finally:
                temporary_path.unlink(missing_ok=True)

    with ThreadPoolExecutor(max_workers=6) as pool:
        list(pool.map(fetch, DEPENDENCIES))


if __name__ == "__main__":
    main()
