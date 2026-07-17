#!/bin/bash

# Diagnostic Script to verify GEMINI_API_KEY availability and test authentication.

echo "===================================================="
echo "    GEMINI API DIAGNOSTICS & AUTHENTICATION CHECK    "
echo "===================================================="
echo ""

# 1. Check for API key in Environment Variables
ENV_KEY="$GEMINI_API_KEY"
echo "Checking Environment Variables..."
if [ -n "$ENV_KEY" ]; then
    MASKED_ENV_KEY="${ENV_KEY:0:8}...${ENV_KEY: -4}"
    echo "✅ Found GEMINI_API_KEY in environment variables: $MASKED_ENV_KEY"
else
    echo "❌ GEMINI_API_KEY is NOT set in environment variables."
fi

# 2. Check for API key in .env file
echo ""
echo "Checking .env file in workspace root..."
if [ -f ".env" ]; then
    echo "✅ .env file exists."
    DOTENV_KEY=$(grep -E "^GEMINI_API_KEY=" .env | cut -d'=' -f2-)
    if [ -n "$DOTENV_KEY" ]; then
        MASKED_DOTENV_KEY="${DOTENV_KEY:0:8}...${DOTENV_KEY: -4}"
        echo "✅ Found GEMINI_API_KEY in .env file: $MASKED_DOTENV_KEY"
        # If env variable wasn't set, use the one from .env
        if [ -z "$ENV_KEY" ]; then
            ENV_KEY="$DOTENV_KEY"
        fi
    else
        echo "⚠️ .env file exists but GEMINI_API_KEY is empty or missing."
    fi
else
    echo "ℹ️ .env file does not exist in workspace root (relying on .env.example fallbacks)."
fi

# 3. Check for .env.example file
echo ""
echo "Checking .env.example file..."
if [ -f ".env.example" ]; then
    echo "✅ .env.example file exists."
    EXAMPLE_KEY=$(grep -E "^GEMINI_API_KEY=" .env.example | cut -d'=' -f2-)
    echo "   Default value in example: $EXAMPLE_KEY"
else
    echo "❌ .env.example file does not exist."
fi

# Determine active key to test
ACTIVE_KEY="$ENV_KEY"
if [ -z "$ACTIVE_KEY" ] || [ "$ACTIVE_KEY" = "MY_GEMINI_API_KEY" ]; then
    echo ""
    echo "❌ No valid active API key found to test. Cannot perform authenticated request."
    echo "   Please configure your API key in the AI Studio secrets panel or the .env file."
    exit 1
fi

echo ""
echo "Using active API key: ${ACTIVE_KEY:0:8}...${ACTIVE_KEY: -4}"

# Function to test an endpoint
test_model() {
    local model_name="$1"
    echo "----------------------------------------------------"
    echo "Testing endpoint model: $model_name"
    echo "----------------------------------------------------"
    
    # Run the curl command and capture HTTP status code and output
    RESPONSE=$(curl -s -w "\nHTTP_STATUS_CODE:%{http_code}" \
        -X POST \
        -H "Content-Type: application/json" \
        -d '{"contents": [{"parts": [{"text": "Hello, confirm you are working."}]}]}' \
        "https://generativelanguage.googleapis.com/v1beta/models/${model_name}:generateContent?key=${ACTIVE_KEY}")

    # Extract body and status code
    STATUS_CODE=$(echo "$RESPONSE" | grep "HTTP_STATUS_CODE:" | cut -d':' -f2)
    BODY=$(echo "$RESPONSE" | sed '/HTTP_STATUS_CODE:/d')

    echo "HTTP Status Code: $STATUS_CODE"
    
    if [ "$STATUS_CODE" -eq 200 ]; then
        echo "✅ SUCCESS! Authentication verified and model is active."
        # Extract a short snippet of the answer
        TEXT_REPLY=$(echo "$BODY" | grep -o '"text": "[^"]*' | head -n 1 | cut -d'"' -f4)
        if [ -n "$TEXT_REPLY" ]; then
            echo "   Response: \"$TEXT_REPLY\""
        else
            echo "   Response (JSON):"
            echo "   $BODY" | tr -d '\n' | cut -c1-150
            echo "..."
        fi
    elif [ "$STATUS_CODE" -eq 401 ]; then
        echo "❌ UNAUTHORIZED (401)! The API key is invalid, expired, or rejected."
        echo "   Response details:"
        echo "   $BODY"
    elif [ "$STATUS_CODE" -eq 404 ]; then
        echo "❌ NOT FOUND (404)! The model name '$model_name' is not recognized or not available."
    else
        echo "❌ FAILED with status code: $STATUS_CODE"
        echo "   Response details:"
        echo "   $BODY"
    fi
    echo ""
}

# Test different candidate models
test_model "gemini-2.5-flash"
test_model "gemini-1.5-flash"
test_model "gemini-3.5-flash"

echo "===================================================="
echo "Diagnostics complete."
echo "===================================================="
