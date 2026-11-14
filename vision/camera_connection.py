"""Explicit-address ONVIF Media/Media2 resolution; no automatic LAN scanning."""
import base64
import datetime
import hashlib
import os
from urllib.parse import quote, urlsplit, urlunsplit
from xml.etree import ElementTree as ET
from xml.sax.saxutils import escape
import requests
from requests.auth import HTTPDigestAuth

DEVICE = 'http://www.onvif.org/ver10/device/wsdl'
MEDIA = 'http://www.onvif.org/ver10/media/wsdl'
MEDIA2 = 'http://www.onvif.org/ver20/media/wsdl'


class CameraConnectionError(Exception):
    pass


def local_name(tag):
    return tag.rsplit('}', 1)[-1]


def first_text(node, name, default=''):
    return next((e.text or default for e in node.iter() if local_name(e.tag) == name), default)


def credential_url(url, username, password):
    p = urlsplit(url)
    if p.scheme not in ('rtsp', 'rtsps', 'http', 'https') or not p.hostname:
        raise CameraConnectionError('Unsupported video URI')
    authority = p.netloc.rsplit('@', 1)[-1]
    if username:
        authority = quote(username, safe='') + ':' + quote(password, safe='') + '@' + authority
    return urlunsplit((p.scheme, authority, p.path, p.query, ''))


class OnvifClient:
    def __init__(self, config):
        self.config = config
        self.endpoint = config['source']
        self.host = urlsplit(self.endpoint).hostname
        self.session = requests.Session()
        # Camera traffic must not unexpectedly go through a system HTTP proxy.
        self.session.trust_env = False
        ca_file = os.environ.get('CAMPUS_CAMERA_CA_FILE')
        if ca_file:
            if not os.path.isfile(ca_file):
                raise CameraConnectionError('Configured camera CA file does not exist')
            self.session.verify = ca_file
        self.user = config.get('username', '')
        self.password = config.get('password', '')
        self.timeout = (config.get('openTimeoutMs', 5000)/1000, config.get('readTimeoutMs', 5000)/1000)
        if self.user:
            self.session.auth = HTTPDigestAuth(self.user, self.password)

    def validate_endpoint(self, url, video=False):
        p = urlsplit(url)
        allowed = ('rtsp', 'rtsps', 'http', 'https') if video else ('http', 'https')
        if p.scheme not in allowed or p.hostname != self.host or p.username or p.fragment:
            raise CameraConnectionError('ONVIF returned an unexpected endpoint; configure a direct stream URL')
        if not video and self.endpoint.startswith('https:') and p.scheme != 'https':
            raise CameraConnectionError('ONVIF attempted an HTTPS downgrade')
        return url

    def soap(self, url, namespace, operation, content=''):
        self.validate_endpoint(url)
        security = ''
        if self.user:
            nonce = os.urandom(20)
            created = datetime.datetime.now(datetime.timezone.utc).strftime('%Y-%m-%dT%H:%M:%SZ')
            digest = base64.b64encode(hashlib.sha1(nonce+created.encode()+self.password.encode()).digest()).decode()
            security = ('<wsse:Security s:mustUnderstand="1"><wsse:UsernameToken>'
                        '<wsse:Username>'+escape(self.user)+'</wsse:Username>'
                        '<wsse:Password Type="http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-username-token-profile-1.0#PasswordDigest">'+digest+'</wsse:Password>'
                        '<wsse:Nonce EncodingType="http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-soap-message-security-1.0#Base64Binary">'+base64.b64encode(nonce).decode()+'</wsse:Nonce>'
                        '<wsu:Created>'+created+'</wsu:Created></wsse:UsernameToken></wsse:Security>')
        xml = ('<s:Envelope xmlns:s="http://www.w3.org/2003/05/soap-envelope" '
               'xmlns:wsse="http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd" '
               'xmlns:wsu="http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd" '
               'xmlns:tt="http://www.onvif.org/ver10/schema"><s:Header>'+security+'</s:Header><s:Body>'
               '<m:'+operation+' xmlns:m="'+namespace+'">'+content+'</m:'+operation+'></s:Body></s:Envelope>')
        try:
            with self.session.post(url, data=xml.encode(), headers={'Content-Type': 'application/soap+xml; charset=utf-8; action="'+namespace+'/'+operation+'"'},
                                   timeout=self.timeout, allow_redirects=False, stream=True) as response:
                if response.status_code != 200:
                    raise CameraConnectionError('ONVIF HTTP response '+str(response.status_code))
                chunks = []; size = 0
                for chunk in response.iter_content(8192):
                    size += len(chunk)
                    if size > 1024*1024:
                        raise CameraConnectionError('ONVIF response too large')
                    chunks.append(chunk)
                raw = b''.join(chunks)
            if b'\x00' in raw or b'<!DOCTYPE' in raw.upper() or b'<!ENTITY' in raw.upper():
                raise CameraConnectionError('ONVIF XML declarations rejected')
            root = ET.fromstring(raw)
            if any(local_name(e.tag) == 'Fault' for e in root.iter()):
                raise CameraConnectionError('ONVIF SOAP fault; check account, permissions and device clock')
            return root
        except (requests.RequestException, ET.ParseError):
            raise CameraConnectionError('ONVIF request or XML parsing failed') from None

    def resolve(self):
        services = []
        try:
            root = self.soap(self.endpoint, DEVICE, 'GetServices', '<m:IncludeCapability>false</m:IncludeCapability>')
            for e in root.iter():
                if local_name(e.tag) == 'Service' and first_text(e, 'Namespace') in (MEDIA, MEDIA2):
                    services.append((first_text(e, 'Namespace'), first_text(e, 'XAddr')))
        except CameraConnectionError:
            pass
        if not services:
            root = self.soap(self.endpoint, DEVICE, 'GetCapabilities', '<m:Category>Media</m:Category>')
            for e in root.iter():
                if local_name(e.tag) == 'Media':
                    services.append((MEDIA, first_text(e, 'XAddr')))
        for namespace, endpoint in sorted(services, key=lambda s: s[0] != MEDIA2):
            try:
                root = self.soap(endpoint, namespace, 'GetProfiles', '<m:Type>VideoEncoder</m:Type>' if namespace == MEDIA2 else '')
                profiles = [e for e in root.iter() if local_name(e.tag) == 'Profiles' and e.get('token')]
                requested = self.config.get('profileToken', '')
                if requested:
                    profiles = [p for p in profiles if p.get('token') == requested]
                else:
                    def rank(p):
                        try: pixels = int(first_text(p, 'Width', '9999'))*int(first_text(p, 'Height', '9999'))
                        except ValueError: pixels = 99999999
                        return (first_text(p, 'Encoding').upper() != 'H264', pixels)
                    profiles.sort(key=rank)
                if not profiles:
                    continue
                token = escape(profiles[0].get('token'))
                if namespace == MEDIA2:
                    protocol = 'RtspUnicast' if self.config.get('transport') == 'udp' else 'RTSP'
                    content = '<m:Protocol>'+protocol+'</m:Protocol><m:ProfileToken>'+token+'</m:ProfileToken>'
                else:
                    protocol = 'UDP' if self.config.get('transport') == 'udp' else 'RTSP'
                    content = '<m:StreamSetup><tt:Stream>RTP-Unicast</tt:Stream><tt:Transport><tt:Protocol>'+protocol+'</tt:Protocol></tt:Transport></m:StreamSetup><m:ProfileToken>'+token+'</m:ProfileToken>'
                stream = first_text(self.soap(endpoint, namespace, 'GetStreamUri', content), 'Uri')
                self.validate_endpoint(stream, video=True)
                return credential_url(stream, self.user, self.password)
            except CameraConnectionError:
                continue
        raise CameraConnectionError('No usable ONVIF media profile; check profile token or configure a direct RTSP URL')


def resolve_source(config):
    if config.get('mode') == 'ONVIF':
        client = OnvifClient(config)
        try:
            return client.resolve()
        finally:
            client.session.close()
    source = config['source']
    return int(source) if source.isdecimal() else credential_url(source, config.get('username', ''), config.get('password', ''))
