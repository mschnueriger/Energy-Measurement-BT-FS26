import http from 'k6/http';
import { check, sleep } from 'k6';

export const options = {
    vus: 1,
    iterations: 30,
};

const baseUrl = __ENV.BASE_URL || 'http://localhost:8080';

export default function () {
    const welcomeRes = http.get(`${baseUrl}/`);
    const findRes = http.get(`${baseUrl}/owners/find`);
    const newOwnerRes = http.get(`${baseUrl}/owners/new`);
    const listRes = http.get(`${baseUrl}/owners`);
    const ownerRes = http.get(`${baseUrl}/owners/1`);
    const editOwnerRes = http.get(`${baseUrl}/owners/1/edit`);

    check(welcomeRes, { 'welcome status is 200': (r) => r.status === 200 });
    check(findRes, { 'owners/find status is 200': (r) => r.status === 200 });
    check(newOwnerRes, { 'new owner form status is 200': (r) => r.status === 200 });
    check(listRes, { 'owners list status is 200': (r) => r.status === 200 });
    check(ownerRes, { 'owner details status is 200': (r) => r.status === 200 });
    check(editOwnerRes, { 'edit owner form status is 200': (r) => r.status === 200 });

    sleep(1);
}
