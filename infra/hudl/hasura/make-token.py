"""Hudl Hasura용 고정 JWT(HS256)를 만든다. 같은 입력이면 항상 같은 토큰.

사용: python3 infra/hudl/hasura/make-token.py > infra/hudl/hasura/token.txt
키는 docker-compose.yml의 HASURA_GRAPHQL_JWT_SECRET과 같아야 한다 (로컬 전용 값).
"""
import base64
import hashlib
import hmac
import json

KEY = "pitch-live-hudl-local-hs256-signing-key-0001"
CLAIMS = {
    "sub": "pitch-live",
    "iat": 1767225600,
    "https://hasura.io/jwt/claims": {
        "x-hasura-default-role": "statsbomb",
        "x-hasura-allowed-roles": ["statsbomb"],
    },
}


def b64url(data: bytes) -> str:
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode()


def encode(obj: dict) -> str:
    return b64url(json.dumps(obj, separators=(",", ":")).encode())


def make_token() -> str:
    signing_input = encode({"alg": "HS256", "typ": "JWT"}) + "." + encode(CLAIMS)
    signature = hmac.new(KEY.encode(), signing_input.encode(), hashlib.sha256).digest()
    return signing_input + "." + b64url(signature)


if __name__ == "__main__":
    print(make_token())
