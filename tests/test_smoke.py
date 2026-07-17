import unittest
from unittest.mock import patch

import requests

import core.config as mem
from core.requester import requester
from core.utils import identify_fields, prepare_request


class SmokeTests(unittest.TestCase):
    def setUp(self):
        mem.var = {'timeout': 0.1}

    def test_prepare_request_relative_action(self):
        form = {'action': 'login'}
        full_url = prepare_request('https://example.com/account', form)
        self.assertEqual(full_url, 'https://example.com/login')

    def test_prepare_request_absolute_action(self):
        form = {'action': 'https://auth.example.com/login'}
        full_url = prepare_request('https://example.com/account', form)
        self.assertEqual(full_url, 'https://auth.example.com/login')

    def test_identify_fields_detects_username_and_password(self):
        inputs = [
            {'name': 'username', 'value': '', 'type': 'text'},
            {'name': 'password', 'value': '', 'type': 'password'},
        ]
        locations = identify_fields(inputs)
        self.assertEqual(locations['username'], 'username')
        self.assertEqual(locations['password'], 'password')

    @patch('requests.get', side_effect=requests.RequestException('boom'))
    def test_requester_returns_empty_on_network_error(self, _mock_get):
        response = requester('https://example.com', method='get')
        self.assertEqual(response, '')


if __name__ == '__main__':
    unittest.main()
