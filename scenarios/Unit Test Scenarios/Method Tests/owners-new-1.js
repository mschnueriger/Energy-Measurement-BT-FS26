import http from 'k6/http';
import { check, sleep } from 'k6';

export const options = {
    vus: 1,
    iterations: 20,
};

const baseUrl = __ENV.BASE_URL || 'http://localhost:8080';

export default function () {
    const res = http.get(`${baseUrl}/owners/new`);

    check(res, {
        'owner new form status is 200': (r) => r.status === 200,
    });

    sleep(1);
}
