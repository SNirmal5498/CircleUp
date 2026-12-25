import json
from pathlib import Path
import sys


def main():
    root = Path.cwd().resolve()
    compose = json.load(sys.stdin)
    backend = [
        {
            "name": pom.parent.name.replace("-", " ").title(),
            "directory": pom.parent.relative_to(root).as_posix(),
        }
        for pom in sorted(root.glob("services/*/pom.xml"))
    ]
    if not backend:
        raise ValueError("No Maven services found")

    images = []
    external_images = set()
    compose_dockerfiles = set()
    for name, service in sorted(compose["services"].items()):
        if "build" not in service:
            external_images.add(service["image"])
            continue
        build = service["build"]
        context = (root / build["context"]).resolve()
        dockerfile = (context / build.get("dockerfile", "Dockerfile")).resolve()
        if not dockerfile.is_file():
            raise ValueError(f"Missing Dockerfile for {name}: {dockerfile}")
        compose_dockerfiles.add(dockerfile)
        images.append({
            "name": name,
            "compose_service": name,
            "context": context.relative_to(root).as_posix(),
            "dockerfile": dockerfile.relative_to(root).as_posix(),
            "image": service["image"],
        })

    # Validate standalone Dockerfiles even before their services are wired into Compose.
    for project in ("services", "gateway", "frontend"):
        for dockerfile in sorted(root.glob(f"{project}/*/Dockerfile")):
            if dockerfile in compose_dockerfiles:
                continue
            context = dockerfile.parent
            images.append({
                "name": context.name,
                "compose_service": "",
                "context": context.relative_to(root).as_posix(),
                "dockerfile": dockerfile.relative_to(root).as_posix(),
                "image": f"circleup-ci:{context.name}",
            })
    if not images:
        raise ValueError("No project Docker images found")

    for filename in sys.argv[1:]:
        with open(filename, encoding="utf-8") as source:
            model = json.load(source)
        external_images.update(
            service["image"] for service in model["services"].values() if "build" not in service
        )
    external_images.difference_update(item["image"] for item in images)

    print("backend=" + json.dumps({"include": backend}, separators=(",", ":")))
    print("images=" + json.dumps({"include": images}, separators=(",", ":")))
    print("external_images=" + json.dumps(sorted(external_images), separators=(",", ":")))


if __name__ == "__main__":
    main()
