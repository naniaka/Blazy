import requests
import warnings

import core.config as mem

warnings.filterwarnings('ignore') # Disable SSL related warnings

def requester(url, payload=None, method='post'):
    """
    central function for making http requests
    returns str on error otherwise response object of requests library
    """
    if payload is None:
        payload = {}

    timeout = float(mem.var.get('timeout', 10))
    method = method.lower()

    try:
        if method == 'get':
            return requests.get(
                url,
                verify=False,
                timeout=timeout,
            )

        return requests.post(
            url,
            data=payload,
            verify=False,
            timeout=timeout,
        )
    except requests.RequestException:
        return ''
